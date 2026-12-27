package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Works out when a chapter's been read to the end: when its last page is on screen and has loaded. A page that
 * can't be loaded doesn't finish the chapter, unless retrying it works. Call it from the main thread.
 */
class ChapterFinishWatcher(private val scope: CoroutineScope) {
    private var waiting: Job? = null
    private var waitingFor: ReaderChapter? = null

    /**
     * Returns whether [page] being on screen finishes its chapter now. If it's the end of the chapter but hasn't
     * loaded yet, [onFinished] is called once it has, unless another page of the same chapter is selected first.
     */
    fun onPageSelected(page: ReaderPage, hasExtraPage: Boolean, onFinished: suspend () -> Unit): Boolean {
        val chapter = page.chapter
        if (waitingFor === chapter) waiting?.cancel()

        // The chapter's own page is used, as the second half of a split page has a status of its own
        val lastPage = lastPageIfReached(chapter, page, hasExtraPage) ?: return false
        if (lastPage.status is Page.State.Ready) return true

        waitingFor = chapter
        waiting = scope.launch {
            lastPage.statusFlow.first { it is Page.State.Ready }
            withContext(NonCancellable) { onFinished() }
        }
        return false
    }

    private fun lastPageIfReached(chapter: ReaderChapter, page: ReaderPage, hasExtraPage: Boolean): ReaderPage? {
        val lastPage = chapter.pages?.lastOrNull() ?: return null
        val reached = (lastPage.index == page.index && page.firstHalf != true) ||
            // For double pages, check if the second to last page is doubled up
            (hasExtraPage && lastPage.index - 1 == page.index)
        return lastPage.takeIf { reached }
    }
}
