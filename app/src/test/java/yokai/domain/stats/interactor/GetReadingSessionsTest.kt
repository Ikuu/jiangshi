package yokai.domain.stats.interactor

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import yokai.domain.stats.ReadingSession
import yokai.domain.stats.ReadingSessionRepository

class GetReadingSessionsTest {
    /** Remembers the times asked for, and has nothing else. */
    private class FakeRepository : ReadingSessionRepository {
        var between: Pair<Long, Long>? = null

        override suspend fun getBetween(start: Long, end: Long): List<ReadingSession> {
            between = start to end
            return emptyList()
        }

        override suspend fun insert(session: ReadingSession) = Unit
        override suspend fun insertAll(sessions: List<ReadingSession>) = Unit
        override suspend fun getAll() = emptyList<ReadingSession>()
        override suspend fun getByManga(mangaSource: Long, mangaUrl: String) = emptyList<ReadingSession>()
        override suspend fun getLatestForChapter(mangaSource: Long, mangaUrl: String, chapterUrl: String): ReadingSession? = null
        override suspend fun update(session: ReadingSession) = Unit
        override suspend fun delete(id: Long) = Unit
        override suspend fun deleteAll() = Unit
    }

    private fun millis(zone: ZoneId, year: Int, month: Int, day: Int) =
        ZonedDateTime.of(year, month, day, 0, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun `a day runs from midnight to midnight where the reading was done`() = runBlocking {
        val zone = ZoneId.of("Europe/London")
        val repository = FakeRepository()

        GetReadingSessions(repository).awaitOn(LocalDate.of(2026, 7, 1), zone)

        assertEquals(millis(zone, 2026, 7, 1) to millis(zone, 2026, 7, 2), repository.between)
    }

    @Test
    fun `the day the clocks go forward is an hour short`() = runBlocking {
        val zone = ZoneId.of("Europe/London")
        val repository = FakeRepository()

        GetReadingSessions(repository).awaitOn(LocalDate.of(2026, 3, 29), zone)

        val (start, end) = repository.between!!
        assertEquals(millis(zone, 2026, 3, 29), start)
        assertEquals(23 * 60 * 60 * 1000L, end - start)
    }
}
