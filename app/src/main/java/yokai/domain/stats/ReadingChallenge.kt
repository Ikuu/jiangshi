package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.track.LinkedSeries
import eu.kanade.tachiyomi.domain.manga.models.Manga
import java.time.LocalDate
import java.time.ZoneId

/** Annual targets are independent of the recurring goal and the Statistics period selector. */
enum class ReadingChallenge(val suggestedTarget: Int) {
    SERIES(12), BACKLOG(100), GENRES(5);

    companion object {
        fun decode(values: Set<String>): Map<ReadingChallenge, Int> = values.mapNotNull { value ->
            val kind = entries.find { it.name == value.substringBefore(':') } ?: return@mapNotNull null
            val count = value.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..999999 } ?: return@mapNotNull null
            kind to count
        }.toMap()

        fun encode(targets: Map<ReadingChallenge, Int>) = targets.map { (kind, target) -> "${kind.name}:$target" }.toSet()
    }
}

data class ChallengeCounts(val year: Int, val counts: Map<ReadingChallenge, Int>) {
    companion object {
        /** First recorded finishes only. A reread cannot clear another item from the backlog. */
        fun calculate(
            sessions: List<ReadingSession>,
            finished: List<FinishedSeries>,
            series: Collection<Manga>,
            chapters: Map<Long, List<Chapter>>,
            today: LocalDate,
            zone: ZoneId,
        ): ChallengeCounts {
            val start = today.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val year = start until today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val genres = mutableSetOf<String>()
            val completions = sessions.filter { it.completed }.groupBy { it.mangaSource to it.mangaUrl }
            var backlog = 0
            for (manga in series) {
                val rows = completions[manga.source to manga.url] ?: continue
                if (rows.any { it.endedAt in year }) {
                    manga.genre?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.let(genres::addAll)
                }
                if (!manga.favorite || manga.date_added !in 1 until start) continue
                val firstFinishes = rows.groupBy { it.chapterUrl }.mapValues { (_, visits) -> visits.minOf { it.endedAt } }
                backlog += chapters[manga.id].orEmpty().filter { it.url in firstFinishes }
                    .groupBy { if (LinkedSeries.isNumbered(it)) it.chapter_number else it.url }
                    .values.count { editions ->
                        editions.any { it.date_fetch in 1 until start && firstFinishes.getValue(it.url) in year } &&
                            editions.none { firstFinishes.getValue(it.url) < start }
                    }
            }
            return ChallengeCounts(
                today.year,
                mapOf(
                    ReadingChallenge.SERIES to finished.count { it.finishedAt in year },
                    ReadingChallenge.BACKLOG to backlog,
                    ReadingChallenge.GENRES to genres.size,
                ),
            )
        }
    }
}
