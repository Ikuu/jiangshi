package yokai.domain.stats

import java.time.LocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GenreStatsTest {
    private val at = LocalDateTime.of(2026, 11, 18, 12, 0)

    @Test
    fun `ties go to the genre covering more series, whatever its capitals`() {
        val series = ReadingStats.seriesStats(
            listOf(
                testSession(at, 20, series = "a"),
                testSession(at, 10, series = "b"),
                testSession(at, 10, series = "c"),
            ),
        )
        val genres = mapOf("a" to "Drama, , drama", "b" to "Action", "c" to "action,Horror")

        assertEquals(
            listOf(GenreStats("Action", 20 * MINUTE, 2), GenreStats("Drama", 20 * MINUTE, 1), GenreStats("Horror", 10 * MINUTE, 1)),
            GenreStats.calculate(series) { genres[it.mangaUrl] },
        )
    }

    @Test
    fun `series without genres are left out`() {
        val series = ReadingStats.seriesStats(listOf(testSession(at, 20)))
        assertEquals(emptyList<GenreStats>(), GenreStats.calculate(series) { null })
    }
}
