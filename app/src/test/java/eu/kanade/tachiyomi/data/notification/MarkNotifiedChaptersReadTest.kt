package eu.kanade.tachiyomi.data.notification

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.track.SetChaptersRead
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.chapter.interactor.UpdateChapter

class MarkNotifiedChaptersReadTest {
    private val manga = mockk<Manga> { every { id } returns 7L }
    private val getChapter = mockk<GetChapter>()
    private val updateChapter = mockk<UpdateChapter>(relaxed = true)
    private val trackManager = mockk<TrackManager>(relaxed = true)
    private val marker = MarkNotifiedChaptersRead(getChapter, SetChaptersRead(updateChapter, trackManager, mockk()))

    private fun chapter(chapterId: Long) = Chapter.create().apply {
        id = chapterId
        url = "/$chapterId"
        name = "Chapter $chapterId"
    }

    @Test
    fun `chapters are marked read on the server too, and removed ones are skipped`() = runBlocking {
        val chapters = listOf(chapter(1), chapter(3))
        coEvery { getChapter.awaitByUrlAndMangaId(any(), 7L, false) } answers {
            chapters.find { it.url == firstArg<String>() }
        }
        val marked = mutableListOf<Chapter>()
        marker.await(manga, listOf("/1", "/2", "/3")) { marked.addAll(it) }

        assertEquals(chapters, marked)
        assertTrue(chapters.all { it.read })
        coVerifyOrder {
            updateChapter.awaitAll(match { updates -> updates.map { it.id to it.read } == listOf(1L to true, 3L to true) })
            trackManager.updateServerChaptersRead(manga, chapters, true)
        }
    }

    @Test
    fun `nothing is sent when every chapter is gone`() = runBlocking {
        coEvery { getChapter.awaitByUrlAndMangaId(any(), 7L, false) } returns null
        marker.await(manga, listOf("/1")) { error("Nothing was marked") }
        coVerify(exactly = 0) { trackManager.updateServerChaptersRead(any(), any(), any()) }
    }
}
