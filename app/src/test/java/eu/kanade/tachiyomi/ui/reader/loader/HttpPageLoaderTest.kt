package eu.kanade.tachiyomi.ui.reader.loader

import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HttpPageLoaderTest {
    private val broken = listOf(Page(0, "", "https://server/image?chapterId=/Chapter/1&page=0"))
    private val fresh = List(3) { Page(it, "", "https://server/image?chapterId=1&page=$it") }

    private val replaced = CompletableDeferred<Unit>()
    private val chapter = ReaderChapter(mockk<Chapter>(relaxed = true))
    private val source = mockk<HttpSource>()
    private val cache = mockk<ChapterCache>(relaxed = true)
    private val loader = HttpPageLoader(chapter, source, cache, mockk(), preview = true) { replaced.complete(Unit) }

    @AfterEach
    fun tearDown() = loader.recycle()

    /** Shows [pages] with the first one failed, and nothing able to load. */
    private fun showFailed(pages: List<Page>): List<ReaderPage> {
        every { cache.isImageInCache(any()) } returns false
        coEvery { source.getImage(any()) } throws IOException()
        val shown = pages.map { page -> ReaderPage(page.index, page.url, page.imageUrl).also { it.chapter = chapter } }
        shown[0].status = Page.State.Error
        chapter.state = ReaderChapter.State.Loaded(shown)
        return shown
    }

    /** Retries [page] and waits for its image to be asked for again. */
    private fun retryAndFail(page: ReaderPage) = runBlocking {
        loader.retryPage(page)
        withTimeout(5000) { page.statusFlow.first { it is Page.State.Error } }
    }

    private fun urls() = runBlocking { loader.getPages() }.map { it.imageUrl }

    @Test
    fun `a saved list with no cached images is replaced by a fresh one`() {
        every { cache.getPageListFromCache(any()) } returns broken
        every { cache.isImageInCache(any()) } returns false
        coEvery { source.getPageList(any()) } returns fresh
        assertEquals(fresh.map { it.imageUrl }, urls())
    }

    @Test
    fun `a saved list with a cached image is used without asking the source`() {
        every { cache.getPageListFromCache(any()) } returns fresh
        every { cache.isImageInCache(any()) } answers { firstArg<String>() == fresh[1].imageUrl }
        assertEquals(fresh.map { it.imageUrl }, urls())
        coVerify(exactly = 0) { source.getPageList(any()) }
    }

    @Test
    fun `the saved list is used if the source can't be reached`() {
        every { cache.getPageListFromCache(any()) } returns fresh
        every { cache.isImageInCache(any()) } returns false
        coEvery { source.getPageList(any()) } throws IOException()
        assertEquals(fresh.map { it.imageUrl }, urls())
    }

    @Test
    fun `the source's error is shown if there is no saved list`() {
        every { cache.getPageListFromCache(any()) } throws NullPointerException()
        coEvery { source.getPageList(any()) } throws IOException("offline")
        assertEquals("offline", assertThrows<IOException> { urls() }.message)
    }

    @Test
    fun `a list is only saved once one of its pages has loaded`() {
        val pages = fresh.map { ReaderPage(it.index, it.url, it.imageUrl) }
        chapter.state = ReaderChapter.State.Loaded(pages)
        pages[0].status = Page.State.Error
        assertNull(loader.pagesToSave())
        pages[1].status = Page.State.Ready
        assertEquals(fresh.map { it.imageUrl }, loader.pagesToSave()?.map { it.imageUrl })
    }

    @Test
    fun `retrying a chapter that failed to open replaces its made-up pages`() {
        showFailed(broken)
        coEvery { source.getPageList(any()) } returns fresh
        loader.retryPage(chapter.pages!!.single())
        runBlocking { withTimeout(5000) { replaced.await() } }
        assertEquals(fresh.map { it.imageUrl }, chapter.pages?.map { it.imageUrl })
        assertEquals(chapter, chapter.pages!!.last().chapter)
    }

    @Test
    fun `retrying while the source is down keeps the pages`() {
        val shown = showFailed(fresh)
        coEvery { source.getPageList(any()) } returns broken
        retryAndFail(shown[0])
        assertEquals(shown, chapter.pages)
        assertEquals(fresh[0].imageUrl, shown[0].imageUrl)
    }

    @Test
    fun `retrying keeps the pages of a chapter that has partly loaded`() {
        val shown = showFailed(fresh)
        shown[1].status = Page.State.Ready
        coEvery { source.getPageList(any()) } returns List(5) { Page(it, "", "https://server/other/$it") }
        retryAndFail(shown[0])
        assertEquals(shown, chapter.pages)
    }

    @Test
    fun `retrying a page uses its new address`() {
        val shown = showFailed(fresh)
        coEvery { source.getPageList(any()) } returns List(3) { Page(it, "", "https://server/new/$it") }
        retryAndFail(shown[0])
        assertEquals("https://server/new/0", shown[0].imageUrl)
        assertEquals(fresh[1].imageUrl, shown[1].imageUrl)
    }
}
