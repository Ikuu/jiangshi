package eu.kanade.tachiyomi.ui.reader

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.w
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.track.interactor.GetTrack

/**
 * Sends reading progress to the server a chapter came from as it's read: the page reached once page turns settle, and
 * that it's finished straight away. Nothing is sent in incognito mode.
 */
class ReaderServerSync(
    private val trackManager: TrackManager = Injekt.get(),
    private val preferences: PreferencesHelper = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val getTrack: GetTrack = Injekt.get(),
) {
    private var suwayomiPageSync: Job? = null
    private var kavitaSync: Job? = null
    private var kavitaSyncIsPage = false
    private val kavitaSyncLock = Any()

    /** Chapters finished in this reader, so going back and forth on the last page doesn't mark them read again */
    private val finishedChapterIds = ConcurrentHashMap.newKeySet<Long>()

    /** Lets a chapter count as finished again after it's marked unread. */
    fun onMarkedUnread(chapter: Chapter) {
        chapter.id?.let(finishedChapterIds::remove)
    }

    /** Call once progress is saved in the app. [finished] is whether [page] was the last one. */
    fun onProgress(manga: Manga, chapter: Chapter, page: Int, finished: Boolean) {
        if (preferences.incognitoMode().get()) return
        val newlyFinished = finished && chapter.id?.let(finishedChapterIds::add) == true
        syncSuwayomi(manga, chapter, newlyFinished)
        syncKavita(manga, chapter, page, newlyFinished)
        if (newlyFinished) {
            launchIO { trackManager.komga.updateChaptersRead(manga, listOf(chapter), true) }
            launchIO { trackManager.linkedSeries.markLinked(manga, listOf(chapter), true) }
        }
    }

    /**
     * Page turns are saved in parallel, so a page can be scheduled after the chapter's finished. Updates go one
     * after another and a page is only sent while the chapter's still unread, so a page can't undo the read mark.
     */
    private fun syncKavita(manga: Manga, chapter: Chapter, page: Int, finished: Boolean) {
        val kavita = trackManager.kavita
        if (!kavita.accept(sourceManager.getOrStub(manga.source))) return
        if (!finished && (chapter.read || page <= 0)) return

        synchronized(kavitaSyncLock) {
            val previous = kavitaSync
            val cancelPrevious = kavitaSyncIsPage
            kavitaSyncIsPage = !finished
            kavitaSync = launchIO {
                // A page still waiting to be sent is dropped. Anything already sending is let finish
                if (cancelPrevious) previous?.cancelAndJoin() else previous?.join()
                if (!finished) delay(PAGE_SYNC_DELAY)
                withContext(NonCancellable) {
                    when {
                        finished -> kavita.updateChaptersRead(manga, listOf(chapter), true)
                        !chapter.read -> kavita.updatePageProgress(manga, chapter, page)
                    }
                }
            }
        }
    }

    /**
     * Suwayomi is where the chapters come from, so this doesn't depend on the tracking settings. Setting the page
     * doesn't change whether a chapter's read there. Finishing a chapter also has the server download the next ones,
     * if that's on.
     */
    private fun syncSuwayomi(manga: Manga, chapter: Chapter, finished: Boolean) {
        val suwayomi = trackManager.suwayomi
        val page = chapter.last_page_read
        val chapterNumber = chapter.chapter_number
        if (chapterNumber < 0f || !suwayomi.accept(sourceManager.getOrStub(manga.source))) return

        if (finished) {
            suwayomiPageSync?.cancel()
            launchIO {
                suwayomi.updateChaptersRead(manga, listOf(chapterNumber), true, preferences.autoUpdateTrack().get())
                suwayomi.downloadAheadOnServer(manga, chapterNumber)
            }
            return
        }
        if (chapter.read || page <= 0) return

        suwayomiPageSync?.cancel()
        suwayomiPageSync = launchIO {
            delay(PAGE_SYNC_DELAY)
            try {
                val url = suwayomi.seriesUrl(manga, getTrack.awaitAllByMangaId(manga.id))
                suwayomi.api.setPageProgress(url, chapterNumber, page)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.w(e) { "Could not update page progress on Suwayomi for ${manga.url}" }
            }
        }
    }

    private companion object {
        const val PAGE_SYNC_DELAY = 5000L
    }
}
