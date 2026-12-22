package eu.kanade.tachiyomi.util.chapter

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.data.track.EnhancedTrackService
import eu.kanade.tachiyomi.data.track.SyncRecords
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.util.system.isOnline
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.w
import eu.kanade.tachiyomi.util.system.withIOContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.chapter.interactor.UpdateChapter
import yokai.domain.track.interactor.GetTrack
import yokai.domain.track.interactor.InsertTrack

/**
 * Brings a tracker and the chapters in the app into step, going by the furthest chapter read in each. Chapters up to
 * [remoteTrack]'s last read chapter are marked read if [TrackService.confirmRead] agrees, then the tracker is moved on if the app is further ahead. It's
 * never moved back, and it's left alone when it's already up to date.
 *
 * Only for trackers that go by the last chapter read, so not ones where [TrackService.syncsChaptersOnRefresh] is off.
 *
 * @param chapters every chapter of the series. A filtered list would hide unread chapters, or all the read ones, and
 * send the wrong position. Chapters without a number are left out, as they can't be placed before or after others.
 * @param remoteTrack the remote Track object.
 * @param service the tracker service.
 * @return the chapters this marked read.
 */
suspend fun <T : Chapter> syncChaptersWithTrackServiceTwoWay(
    chapters: List<T>,
    remoteTrack: Track,
    service: TrackService,
    updateChapter: UpdateChapter = Injekt.get(),
    insertTrack: InsertTrack = Injekt.get(),
): List<T> = withIOContext {
    if (service !is EnhancedTrackService || !service.syncsChaptersOnRefresh) {
        return@withIOContext emptyList()
    }

    val sortedChapters = chapters.filter { it.isRecognizedNumber }.sortedBy { it.chapter_number }
    val remoteLastRead = remoteTrack.last_chapter_read
    val upToRemote = sortedChapters.filter { !it.read && it.chapter_number <= remoteLastRead }
    val newlyRead = if (upToRemote.isEmpty()) {
        upToRemote
    } else {
        try {
            service.confirmRead(remoteTrack, upToRemote)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not check which chapters are read on the tracker" }
            emptyList()
        }
    }
    if (newlyRead.isNotEmpty()) {
        newlyRead.forEach { it.read = true }
        updateChapter.awaitAll(newlyRead.map(Chapter::toProgressUpdate))
    }

    // only take into account continuous reading
    val localLastRead = sortedChapters.takeWhile { it.read }.lastOrNull()?.chapter_number ?: 0F
    if (localLastRead <= remoteLastRead) return@withIOContext newlyRead

    try {
        remoteTrack.last_chapter_read = localLastRead
        service.update(remoteTrack)
        insertTrack.await(remoteTrack)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Logger.w(e)
    }
    newlyRead
}

private var trackingJobs = HashMap<Long, Pair<Job?, Float?>>()

/**
 * Starts the service that updates the last chapter read in sync services. This operation
 * will run in a background thread and errors are ignored.
 */
fun updateTrackChapterMarkedAsRead(
    preferences: PreferencesHelper,
    newLastChapter: Chapter?,
    mangaId: Long?,
    delay: Long = 3000,
    fetchTracks: (suspend () -> Unit)? = null,
) {
    if (!preferences.trackMarkedAsRead().get()) return
    mangaId ?: return

    val newChapterRead = newLastChapter?.chapter_number ?: 0f

    // To avoid unnecessary calls if multiple marked as read for same manga
    if ((trackingJobs[mangaId]?.second ?: 0f) < newChapterRead) {
        trackingJobs[mangaId]?.first?.cancel()

        // We want these to execute even if the presenter is destroyed
        trackingJobs[mangaId] = launchIO {
            delay(delay)
            updateTrackChapterRead(preferences, mangaId, newChapterRead)
            fetchTracks?.invoke()
            trackingJobs.remove(mangaId)
        } to newChapterRead
    }
}

/**
 * Moves the series' trackers on to [newChapterRead]. Does nothing in incognito mode.
 *
 * Services sent each chapter as it's read only have the position shown in the app moved on, as updating the service
 * would mark chapters skipped before this one read.
 */
suspend fun updateTrackChapterRead(
    preferences: PreferencesHelper,
    mangaId: Long?,
    newChapterRead: Float,
    retryWhenOnline: Boolean = false,
    getTrack: GetTrack = Injekt.get(),
    insertTrack: InsertTrack = Injekt.get(),
    trackManager: TrackManager = Injekt.get(),
): List<Pair<TrackService, String?>> {
    if (preferences.incognitoMode().get()) return emptyList()
    val trackList = getTrack.awaitAllByMangaId(mangaId)
    val failures = mutableListOf<Pair<TrackService, String?>>()
    trackList.map { track ->
        val service = trackManager.getService(track.sync_id)
        if (service != null && service.isLogged && newChapterRead > track.last_chapter_read) {
            if (service.syncsEachChapter) {
                service.showReadUpTo(track, newChapterRead, insertTrack)
            } else if (retryWhenOnline && !preferences.context.isOnline()) {
                delayTrackingUpdate(preferences, mangaId, newChapterRead, track)
            } else if (preferences.context.isOnline()) {
                try {
                    track.last_chapter_read = newChapterRead
                    service.update(track, true)
                    insertTrack.await(track)
                } catch (e: Exception) {
                    Logger.e(e) { "Unable to update tracker [tracker id ${track.sync_id}]" }
                    failures.add(service to e.localizedMessage)
                    if (retryWhenOnline) {
                        delayTrackingUpdate(preferences, mangaId, newChapterRead, track)
                    }
                }
            }
        }
    }
    return failures
}

/** Moves on the position shown in the app, for services that are sent each chapter as it's read. */
private suspend fun TrackService.showReadUpTo(track: Track, newChapterRead: Float, insertTrack: InsertTrack) {
    track.last_chapter_read = newChapterRead
    updateTrackStatus(track, true)
    insertTrack.await(track)
}

/**
 * Moves on the position shown for a series whose chapters up to [newChapterRead] were marked read by the one it's
 * linked with. Its server has been sent them already. Trackers that aren't servers are left for the series being read.
 */
suspend fun updateLinkedTrackPosition(
    mangaId: Long,
    newChapterRead: Float,
    getTrack: GetTrack = Injekt.get(),
    insertTrack: InsertTrack = Injekt.get(),
    trackManager: TrackManager = Injekt.get(),
) {
    getTrack.awaitAllByMangaId(mangaId).forEach { track ->
        val service = trackManager.getService(track.sync_id) ?: return@forEach
        if (service.syncsEachChapter && service.isLogged && newChapterRead > track.last_chapter_read) {
            service.showReadUpTo(track, newChapterRead, insertTrack)
        }
    }
}

private suspend fun delayTrackingUpdate(
    preferences: PreferencesHelper,
    mangaId: Long?,
    newChapterRead: Float,
    track: Track,
) {
    Injekt.get<SyncRecords>().addTracking(mangaId ?: return, track.sync_id, newChapterRead)
    DelayedTrackingUpdateJob.setupTask(preferences.context)
}
