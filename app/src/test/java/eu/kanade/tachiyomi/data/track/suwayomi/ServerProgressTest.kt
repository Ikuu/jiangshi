package eu.kanade.tachiyomi.data.track.suwayomi

import eu.kanade.tachiyomi.data.database.models.Chapter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ServerProgressTest {
    @Test
    fun `background sync forwards only new reads once and leaves queued changes alone`() {
        val chapters = (1..6).map { number ->
            Chapter.create().apply {
                chapter_number = number.toFloat()
                read = number == 2 || number == 3
            }
        }
        val remote = (1..6).map { number ->
            val state = ChapterUser(isRead = number in listOf(1, 2, 4), isBookmarked = number == 5, lastPageRead = if (number == 6) 5 else 0)
            ChapterNode(number, number.toFloat(), 20, user = state)
        }.groupBy { it.chapterNumber }
        fun sync() = applyServerProgress(chapters, remote, setOf(4f), emptySet(), true, true)

        val result = sync()
        assertEquals(listOf(1f), result.newlyRead.map { it.chapter_number })
        assertEquals(listOf(1f, 3f, 5f, 6f), result.changed.map { it.chapter_number })
        assertFalse(chapters[3].read)
        assertTrue(chapters[4].bookmark)
        assertEquals(5, chapters[5].last_page_read)
        assertTrue(sync().newlyRead.isEmpty())
    }
}
