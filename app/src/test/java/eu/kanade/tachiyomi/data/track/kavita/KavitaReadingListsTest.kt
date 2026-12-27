package eu.kanade.tachiyomi.data.track.kavita

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KavitaReadingListsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun item(order: Int, series: Int, chapter: Int, read: Boolean = false, format: Int = 1) =
        ReadingListItemDto(order, chapter, series, seriesFormat = format, pagesRead = if (read) 20 else 0, pagesTotal = 20)

    /** Two issues of series 1, one of series 2, then back to series 1 */
    private val crossover = listOf(item(0, 1, 11, read = true), item(1, 1, 12), item(2, 2, 21), item(3, 1, 13))

    private fun ids(items: List<ReadingListItemDto>) = items.map { it.chapterId }

    @Test
    fun `items are read from Kavita's response`() {
        val body = """[{"id":5,"order":0,"chapterId":36,"seriesId":2,"seriesName":"Series","seriesFormat":1,"pagesRead":24,
            "pagesTotal":24,"chapterNumber":"36","title":"Issue #36","releaseDate":"2026-01-01","summary":null}]"""
        val item = json.decodeFromString<List<ReadingListItemDto>>(body).single()
        assertEquals(36, item.chapterId)
        assertEquals("Issue #36", item.title)
        assertTrue(item.isRead)
    }

    @Test
    fun `items are put in the list's order without EPUBs`() {
        val items = listOf(item(2, 1, 12), item(0, 1, 11), item(1, 3, 31, format = KavitaApi.EPUB_FORMAT))
        assertEquals(listOf(11, 12), ids(KavitaReadingLists.readable(items)))
    }

    @Test
    fun `the reader gets the chapters in a row from one series`() {
        assertEquals(listOf(11, 12), ids(KavitaReadingLists.runAround(crossover, 11)))
        assertEquals(listOf(11, 12), ids(KavitaReadingLists.runAround(crossover, 12)))
        assertEquals(listOf(21), ids(KavitaReadingLists.runAround(crossover, 21)))
        assertEquals(listOf(13), ids(KavitaReadingLists.runAround(crossover, 13)))
    }

    @Test
    fun `next is the first unread chapter further down the list`() {
        assertEquals(listOf(21, 13), ids(KavitaReadingLists.unreadAfter(crossover, 12)))
        val partlyRead = crossover.map { if (it.chapterId == 21) it.copy(pagesRead = it.pagesTotal) else it }
        assertEquals(listOf(13), ids(KavitaReadingLists.unreadAfter(partlyRead, 12)))
        assertTrue(KavitaReadingLists.unreadAfter(crossover, 13).isEmpty())
    }

    @Test
    fun `a chapter no longer on the list has nothing around or after it`() {
        assertTrue(KavitaReadingLists.runAround(crossover, 99).isEmpty())
        assertTrue(KavitaReadingLists.unreadAfter(crossover, 99).isEmpty())
    }
}
