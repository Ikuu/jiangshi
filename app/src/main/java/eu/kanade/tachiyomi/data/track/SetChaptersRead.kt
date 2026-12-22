package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.util.chapter.updateTrackChapterMarkedAsRead
import yokai.domain.chapter.interactor.UpdateChapter

/**
 * Marks chapters read or unread by hand. Every screen that can goes through here, so they all do the same: save it in
 * the app, send it to the server the chapters came from and to a linked series, and move trackers on.
 *
 * Screens where it can be undone call the steps one by one, leaving the last ones until it can't be.
 */
class SetChaptersRead(
    private val updateChapter: UpdateChapter,
    private val trackManager: TrackManager,
    private val preferences: PreferencesHelper,
) {
    /** Saves it in the app, then sends it to the server. */
    suspend fun await(manga: Manga, chapters: List<Chapter>, read: Boolean, lastPageRead: Int = 0, pagesLeft: Int = 0) {
        saveInApp(chapters, read, lastPageRead, pagesLeft)
        sendToServers(manga, chapters, read)
    }

    /** Sets it on [chapters] and saves them. [lastPageRead] and [pagesLeft] are for unread ones, to undo marking them read. */
    suspend fun saveInApp(chapters: List<Chapter>, read: Boolean, lastPageRead: Int = 0, pagesLeft: Int = 0) {
        chapters.forEach {
            it.read = read
            if (!read) {
                it.last_page_read = lastPageRead
                it.pages_left = pagesLeft
            }
        }
        updateChapter.awaitAll(chapters.filter { it.id != null }.map(Chapter::toProgressUpdate))
    }

    /** Without this, the next sync sees them as they were on the server and sets them back. */
    suspend fun sendToServers(manga: Manga, chapters: List<Chapter>, read: Boolean) =
        trackManager.updateServerChaptersRead(manga, chapters, read)

    /**
     * Moves trackers on to the last of [chapters], now they're read, if they're set to be updated when chapters are
     * marked read. Carries on after the screen is closed. [onUpdated] is called once it's done.
     */
    fun updateTrackers(
        mangaId: Long?,
        chapters: Collection<Chapter>,
        delay: Long = 3000,
        onUpdated: (suspend () -> Unit)? = null,
    ) = updateTrackChapterMarkedAsRead(preferences, chapters.maxByOrNull { it.chapter_number }, mangaId, delay, onUpdated)
}
