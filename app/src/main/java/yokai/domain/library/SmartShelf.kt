package yokai.domain.library

import eu.kanade.tachiyomi.data.database.models.LibraryManga
import java.time.LocalDate
import java.time.ZoneId
import yokai.domain.stats.interactor.GetFinishedSeries

enum class SmartShelf {
    NEARLY_FINISHED, PAUSED, BINGE, SIX_MONTHS;

    fun select(library: List<LibraryManga>, today: LocalDate, zone: ZoneId): List<LibraryManga> {
        fun through(date: LocalDate) = 1L until date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val month = through(today.minusDays(30))
        val sixMonths = through(today.minusMonths(6))
        val matches = library.filter {
            when (this) {
                NEARLY_FINISHED -> it.hasRead && it.unread in 1..3 && it.manga.status in GetFinishedSeries.FINISHED_STATUSES
                PAUSED -> it.lastRead in month && it.totalChapters > 0 &&
                    it.read.toDouble() / it.totalChapters in 0.25..0.75
                BINGE -> it.unread >= 5
                SIX_MONTHS -> it.unread > 0 && it.lastRead in sixMonths
            }
        }
        return when (this) {
            NEARLY_FINISHED -> matches.sortedBy { it.unread }
            BINGE -> matches.sortedByDescending { it.unread }
            else -> matches.sortedBy { it.lastRead }
        }
    }
}
