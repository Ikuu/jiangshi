package yokai.domain.stats.interactor

import java.time.LocalDate
import java.time.ZoneId
import yokai.domain.stats.ReadingSessionRepository

class GetReadingSessions(private val repository: ReadingSessionRepository) {
    suspend fun awaitAll() = repository.getAll()

    /** The sessions started on [date], as the streak and reading calendar count them. */
    suspend fun awaitOn(date: LocalDate, zone: ZoneId) = repository.getBetween(
        date.atStartOfDay(zone).toInstant().toEpochMilli(),
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
    )

    suspend fun awaitByManga(mangaSource: Long, mangaUrl: String) = repository.getByManga(mangaSource, mangaUrl)
}
