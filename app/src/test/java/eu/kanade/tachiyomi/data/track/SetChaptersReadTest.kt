package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.domain.manga.models.Manga
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import yokai.domain.chapter.interactor.UpdateChapter

class SetChaptersReadTest {
    private val manga = mockk<Manga>()
    private val updateChapter = mockk<UpdateChapter>(relaxed = true)
    private val trackManager = mockk<TrackManager>(relaxed = true)
    private val setChaptersRead = SetChaptersRead(updateChapter, trackManager, mockk())

    private fun chapter(isRead: Boolean) = Chapter.create().apply {
        id = 1
        url = "/1"
        name = "Chapter 1"
        read = isRead
        last_page_read = 6
        pages_left = 4
    }

    @Test
    fun `marking unread starts the chapter again and tells the server`() = runBlocking {
        val chapter = chapter(isRead = true)
        setChaptersRead.await(manga, listOf(chapter), false)
        assertEquals(listOf(false, 0, 0), listOf(chapter.read, chapter.last_page_read, chapter.pages_left))
        coVerifyOrder {
            updateChapter.awaitAll(match { it.single().read == false && it.single().lastPageRead == 0L })
            trackManager.updateServerChaptersRead(manga, listOf(chapter), false)
        }
    }

    @Test
    fun `undoing puts the page back`() = runBlocking {
        val chapter = chapter(isRead = true)
        setChaptersRead.saveInApp(listOf(chapter), false, lastPageRead = 6, pagesLeft = 4)
        coVerify { updateChapter.awaitAll(match { it.single().lastPageRead == 6L && it.single().pagesLeft == 4L }) }
        coVerify(exactly = 0) { trackManager.updateServerChaptersRead(any(), any(), any()) }
    }
}
