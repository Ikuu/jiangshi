package yokai.domain.stats

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReadingHabitsTest {
    private val start = LocalDateTime.of(2026, 12, 20, 23, 50)
    private fun session(minute: Long, chapter: String, series: String = "a") =
        testSession(start.plusMinutes(minute), 5, series, chapter, completed = true)

    @Test
    fun `sittings cross midnight and count active minutes only up to a 15 minute gap`() {
        val sessions = listOf(session(41, "3"), session(0, "1"), session(20, "2"))
        val habits = ReadingHabits.calculate(sessions)
        assertEquals(2, habits.sittings)
        assertEquals(450_000L, habits.medianDuration)
        assertEquals("A" to 1, habits.favouriteBinge)
        val records = SeriesRecords.calculate(sessions, emptyList(), ZoneOffset.UTC)
        assertEquals(10 * MINUTE, records.longestBinge?.value)
        assertEquals(2L, records.mostInDay?.value)
        assertEquals(2L, records.longestRunning?.value)
        assertNull(records.quickestFinish)
    }

    @Test
    fun `repeats and a switch of series or source do not make a binge`() {
        val sessions = listOf(session(0, "1"), session(5, "1"), session(10, "2", "b"),
            session(15, "3"), session(20, "4").copy(mangaSource = 2))
        assertNull(ReadingHabits.calculate(sessions).favouriteBinge)
        assertNull(SeriesRecords.calculate(sessions, emptyList(), ZoneOffset.UTC).longestBinge)
    }

    @Test
    fun `the finish uses elapsed time to first completion and ignores later rereads`() {
        val sessions = listOf(session(0, "1"), session(10, "2"), session(60, "1"), session(90, "1", "b"))
        val finished = FinishedSeries.calculate(sessions, setOf(1L to "a"))
        val records = SeriesRecords.calculate(sessions, finished, ZoneOffset.UTC)
        assertEquals(15 * MINUTE, records.quickestFinish?.value)
        assertEquals("A", records.quickestFinish?.title)
    }

    @Test
    fun `period filters habits but records keep all reading`() {
        val sessions = listOf(session(0, "1"), session(5, "2"), session(60 * 24 * 10, "3"))
        val stats = ReadingStats.calculate(sessions, StatsPeriod.WEEK, start.plusDays(11).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        assertEquals(1, stats.habits.sittings)
        assertNull(stats.habits.favouriteBinge)
        assertEquals("A", SeriesRecords.calculate(sessions, emptyList(), ZoneOffset.UTC).longestBinge?.title)
        assertEquals(0, ReadingHabits.calculate(emptyList()).sittings)
    }
}
