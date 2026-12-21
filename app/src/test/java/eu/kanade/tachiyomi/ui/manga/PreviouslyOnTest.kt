package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.History
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class PreviouslyOnTest {
    @Test
    fun `the last three pages stop at the saved index without changing progress`() {
        val chapter = Chapter.create().apply { last_page_read = 5 }
        assertEquals(3..5, PreviouslyOn.pages(chapter, 18))
        assertEquals(0..1, PreviouslyOn.pages(chapter, 2))
        assertEquals(5, chapter.last_page_read)
        assertEquals(false, chapter.read)
        assertEquals(IntRange.EMPTY, PreviouslyOn.pages(chapter, 0))
    }

    @Test
    fun `a finished spread includes its second page and a reread stops where it was left`() {
        val chapter = Chapter.create().apply { read = true; pages_left = 2; last_page_read = 8 }
        assertEquals(7..9, PreviouslyOn.pages(chapter, 10))
        chapter.pages_left = 9
        chapter.last_page_read = 1
        assertEquals(0..1, PreviouslyOn.pages(chapter, 10))
    }

    @Test
    fun `only actual visits to available chapters with progress count`() {
        val chapter = Chapter.create().apply { id = 1; pages_left = 10 }
        val marked = Chapter.create().apply { id = 2; read = true }
        val history = listOf(History.mapper(1, 1, 100, 10), History.mapper(2, 3, 200, 10))
        assertSame(chapter, PreviouslyOn.lastChapter(history, listOf(marked, chapter)))
        assertEquals(0..0, PreviouslyOn.pages(chapter, 10))
        assertNull(PreviouslyOn.lastChapter(history, listOf(marked)))
        assertNull(PreviouslyOn.lastChapter(emptyList(), listOf(chapter)))
    }
}
