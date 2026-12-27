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
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HttpPageLoaderTest {
    private val broken = listOf(Page(0, "", "https://server/image?chapterId=/Chapter/1&page=0"))
    private val fresh = List(3) { Page(it, "", "https://server/image?chapterId=1&page=$it") }

    private val chapter = ReaderChapter(mockk<Chapter>(relaxed = true))
    private val source = mockk<HttpSource>()
    private val cache = mockk<ChapterCache>(relaxed = true)
    private val loader = HttpPageLoader(chapter, source, cache, mockk(), preview = true)

    @AfterEach
    fun tearDown() = loader.recycle()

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
}
