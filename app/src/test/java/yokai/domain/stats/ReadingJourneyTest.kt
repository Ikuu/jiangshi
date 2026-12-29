package yokai.domain.stats

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReadingJourneyTest {
    private val start = LocalDateTime.of(2026, 12, 1, 12, 0)
    private fun read(day: Long, chapter: String, minute: Long = 0) =
        testSession(start.plusDays(day).plusMinutes(minute), 4, chapter = chapter, completed = true)

    @Test
    fun `a later reread leaves the finish on the right day and the daily totals intact`() {
        val rows = listOf(read(9, "1"), read(1, "2"), read(0, "1"), read(9, "1", 40))
        val finish = FinishedSeries.calculate(rows, setOf(1L to "a")).single()
        val days = JourneyDay.timeline(rows, 1, "a", finish, ZoneOffset.UTC)
        assertEquals(3, days.size)
        assertTrue(days.last().first)
        assertTrue(days[1].finished)
        assertFalse(days.first().finished)
        assertEquals(7, days.first().daysAway)
        assertEquals(1, days.first().rereads)
        assertEquals(0, days.first().biggestBinge)
        assertEquals(8 * MINUTE, days.first().day.time)
    }

    @Test
    fun `crossing midnight keeps a binge together but changing source ends it`() {
        val rows = listOf(read(0, "1"), read(0, "2", 6), read(0, "3", 12).copy(mangaSource = 2), read(0, "4", 18))
        val days = JourneyDay.timeline(rows, 1, "a", null, ZoneOffset.ofHoursMinutes(11, 0))
        assertEquals(2, days.single().biggestBinge)
        val night = rows.map { it.copy(startedAt = it.startedAt + 55 * MINUTE, endedAt = it.endedAt + 55 * MINUTE) }
        val midnight = JourneyDay.timeline(night, 1, "a", null, ZoneOffset.ofHours(11))
        assertEquals(2, midnight.last().biggestBinge)
        assertFalse(midnight.first().highlight)
    }

    @Test
    fun `a resumed chapter is not a reread and six days away is a normal day`() {
        val rows = listOf(read(0, "1").copy(completed = false), read(7, "1"))
        assertFalse(JourneyDay.timeline(rows, 1, "a", null, ZoneOffset.UTC).first().highlight)
        assertTrue(JourneyDay.timeline(rows, 2, "a", null, ZoneOffset.UTC).isEmpty())
    }
}
