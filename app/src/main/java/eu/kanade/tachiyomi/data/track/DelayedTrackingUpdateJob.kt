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
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.manga.interactor.GetManga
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
                val manager = Injekt.get<TrackManager>()
                sendTrackers()
                manager.suwayomi.sendAllPendingMarks()
                manager.kavita.sendAllPendingMarks()
                Injekt.get<PreferencesHelper>().trackingsToAddOnline().get().size + manager.suwayomi.allPendingMarks().size +
                    manager.suwayomi.allPendingBookmarks().size + manager.kavita.allPendingMarks().size
            }
        }

        private suspend fun sendTrackers() {
            val preferences = Injekt.get<PreferencesHelper>()
            val trackManager = Injekt.get<TrackManager>()
            val getManga = Injekt.get<GetManga>()
            val getTrack = Injekt.get<GetTrack>()
            val insertTrack = Injekt.get<InsertTrack>()
            // Suwayomi's are sent with its read marks
            val queued = preferences.trackingsToAddOnline().get()
                .filterTo(mutableSetOf()) { it.split(":").getOrNull(1) != TrackManager.SUWAYOMI.toString() }
            // Entries that were sent or can't ever be sent, and so can leave the queue
            val handled = queued.toMutableSet()
            val trackings = queued.mapNotNull {
                val items = it.split(":")
                if (items.size != 3) {
                    null
                } else {
                    val mangaId = items[0].toLongOrNull() ?: return@mapNotNull null
                    val trackId = items[1].toLongOrNull() ?: return@mapNotNull null
                    val chapterNumber = items[2].toFloatOrNull() ?: return@mapNotNull null
                    mangaId to (trackId to chapterNumber) to it
                }
            }.groupBy { it.first.first }
            trackings.forEach {
                val mangaId = it.key
                val manga = getManga.awaitById(mangaId) ?: return@forEach
                val trackList = getTrack.awaitAllByMangaId(manga.id)
                it.value.forEach { (tC, entry) ->
                    val trackChapter = tC.second
                    val service = trackManager.getService(trackChapter.first)
                    val track = trackList.find { track -> track.sync_id == trackChapter.first }
                    // Older versions queued updates for Kavita, which is sent each chapter instead
                    if (service != null && !service.syncsEachChapter && track != null && trackChapter.second >= track.last_chapter_read) {
                        try {
                            track.last_chapter_read = trackChapter.second
                            service.update(track, true)
                            insertTrack.await(track)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            Logger.e(e) { "Unable to update tracker [tracker id ${track.sync_id}]" }
                            // Network being up doesn't mean the tracker is reachable (e.g. a VPN still
                            // connecting), so keep it for the next attempt
                            handled.remove(entry)
                        }
                    }
                }
            }
            // Re-read so entries queued while this ran aren't lost
            preferences.updatePendingTracks { it - handled }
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
