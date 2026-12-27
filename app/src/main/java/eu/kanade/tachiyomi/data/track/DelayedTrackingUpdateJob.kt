package eu.kanade.tachiyomi.data.track

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import co.touchlab.kermit.Logger
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.track.interactor.GetTrack
import yokai.domain.track.interactor.InsertTrack

class DelayedTrackingUpdateJob(context: Context, workerParams: WorkerParameters) :
    CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val remaining = sendQueued()
        return if (remaining == 0) {
            Result.success()
        } else if (runAttemptCount < MAX_ATTEMPTS) {
            Result.retry()
        } else {
            // Stop retrying, but leave them queued for when the next update schedules this job
            Result.success()
        }
    }

    companion object {
        private const val TAG = "DelayedTrackingUpdate"
        private const val MAX_ATTEMPTS = 8

        private val sending = Mutex()

        /** Serialize manual and background retries. A successful retry only clears its own snapshot. */
        suspend fun sendQueued(): Int = withContext(Dispatchers.IO) {
            sending.withLock {
                sendTrackers()
                Injekt.get<TrackManager>().sendAllPendingMarks()
                Injekt.get<SyncRecords>().pendingCount() + Injekt.get<TrackManager>().kavitaBookmarks.sendWaiting()
            }
        }

        private suspend fun sendTrackers() {
            val records = Injekt.get<SyncRecords>()
            val trackManager = Injekt.get<TrackManager>()
            val getTrack = Injekt.get<GetTrack>()
            val insertTrack = Injekt.get<InsertTrack>()
            // Suwayomi's are sent with its read marks
            val queued = records.trackings().filter { it.syncId != TrackManager.SUWAYOMI }
            // Ones that were sent or can't ever be sent, and so can leave the queue. One that moved on meanwhile stays
            val handled = queued.toMutableSet()
            queued.groupBy { it.mangaId }.forEach { (mangaId, trackings) ->
                val tracks = getTrack.awaitAllByMangaId(mangaId)
                trackings.forEach { tracking ->
                    val service = trackManager.getService(tracking.syncId)
                    val track = tracks.find { it.sync_id == tracking.syncId }
                    // Older versions queued updates for Kavita and Komga, which are sent each chapter instead
                    if (service != null && !service.syncsEachChapter && track != null && tracking.lastChapterRead >= track.last_chapter_read) {
                        try {
                            track.last_chapter_read = tracking.lastChapterRead
                            service.update(track, true)
                            insertTrack.await(track)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            Logger.e(e) { "Unable to update tracker [tracker id ${track.sync_id}]" }
                            // Network being up doesn't mean the tracker is reachable (e.g. a VPN still
                            // connecting), so keep it for the next attempt
                            handled.remove(tracking)
                        }
                    }
                }
            }
            records.removeTrackings(handled)
        }

        fun setupTask(context: Context) {
            val constraints =
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = OneTimeWorkRequestBuilder<DelayedTrackingUpdateJob>()
                .setConstraints(constraints)
                .setInitialDelay(20, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
                .addTag(TAG)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
