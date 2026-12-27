package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChapterFinishWatcherTest {
    private var finished = 0

    private fun pages(count: Int): List<ReaderPage> {
        val chapter = ReaderChapter(mockk<Chapter>(relaxed = true))
        val pages = List(count) { ReaderPage(it).apply { this.chapter = chapter } }
        chapter.state = ReaderChapter.State.Loaded(pages)
        return pages
    }

    private fun TestScope.select(watcher: ChapterFinishWatcher, page: ReaderPage, extra: Boolean = false): Boolean =
        watcher.onPageSelected(page, extra) { finished++ }.also { runCurrent() }

    @Test
    fun `a loaded last page finishes the chapter straight away`() = runTest {
        val watcher = ChapterFinishWatcher(backgroundScope)
        val pages = pages(3).onEach { it.status = Page.State.Ready }
        assertFalse(select(watcher, pages[1]))
        assertTrue(select(watcher, pages[2]))
        assertTrue(select(watcher, pages[1], extra = true))
        assertEquals(0, finished)
    }

    @Test
    fun `a single page that fails to load doesn't finish the chapter until a retry works`() = runTest {
        val watcher = ChapterFinishWatcher(backgroundScope)
        val page = pages(1).single()
        assertFalse(select(watcher, page))
        page.status = Page.State.Error
        runCurrent()
        assertEquals(0, finished)
        page.status = Page.State.Ready
        runCurrent()
        assertEquals(1, finished)
    }

    @Test
    fun `going back before the last page loads doesn't finish the chapter`() = runTest {
        val watcher = ChapterFinishWatcher(backgroundScope)
        val pages = pages(3)
        assertFalse(select(watcher, pages[2]))
        assertFalse(select(watcher, pages[1]))
        pages[2].status = Page.State.Ready
        runCurrent()
        assertEquals(0, finished)
    }

    @Test
    fun `moving on to the next chapter still finishes this one once its last page loads`() = runTest {
        val watcher = ChapterFinishWatcher(backgroundScope)
        val last = pages(3)[2]
        assertFalse(select(watcher, last))
        assertFalse(select(watcher, pages(3)[0]))
        last.status = Page.State.Ready
        runCurrent()
        assertEquals(1, finished)
    }

    @Test
    fun `a split last page finishes the chapter on its second half`() = runTest {
        val watcher = ChapterFinishWatcher(backgroundScope)
        val page = pages(1).single().apply {
            status = Page.State.Ready
            firstHalf = true
        }
        assertFalse(select(watcher, page))
        assertTrue(select(watcher, InsertPage(page)))
    }
}
