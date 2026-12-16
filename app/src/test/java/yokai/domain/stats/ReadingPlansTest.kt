package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.MangaImpl
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReadingPlansTest {
    @Test
    fun `visible pages are excluded and the last page has no remaining time label`() {
        val pace = Pace(30_000.0, null)
        assertEquals(450_000L, pace.afterPage(5, 20, false))
        assertEquals(420_000L, pace.afterPage(5, 20, true))
        assertEquals(420_000L, Pace(null, 600_000.0).afterPage(5, 20, true))
        assertNull(pace.afterPage(19, 20, true))
        assertNull(pace.afterPage(20, 20, false))
        assertNull(Pace(null, null).afterPage(5, 20, false))
    }

    @Test
    fun `time budget includes exact fits and prioritises chapters in progress`() {
        fun pick(minutes: Long, started: Boolean = false) = ReadingSuggestion(
            MangaImpl().apply { title = "Test" },
            Chapter.create().apply { last_page_read = if (started) 4 else 0 },
            minutes * 60_000L,
            lastRead = 0L,
        )
        val choices = listOf(pick(16), pick(15), pick(5, true), pick(6), pick(12))
        assertEquals(listOf(choices[2], choices[1], choices[4]), ReadingSuggestion.forMinutes(choices, 15))
        assertEquals(emptyList<ReadingSuggestion>(), ReadingSuggestion.forMinutes(choices, 4))
    }

    @Test
    fun `backlog keeps zero counts skips gaps and lets destination dates win`() {
        val saved = Backlog.decode(setOf("2026-12-10:25", "2026-12-13:10", "invalid", "2026-12-14:-1"))
        val local = Backlog.decode(setOf("2026-12-13:0"))
        val merged = Backlog.decode(Backlog.encode(saved + local))
        assertEquals(listOf(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 13)), merged.keys.toList())
        assertEquals(listOf(25, 0), merged.values.toList())
    }
}
