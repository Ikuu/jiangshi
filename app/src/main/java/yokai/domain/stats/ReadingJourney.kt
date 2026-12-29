package yokai.domain.stats

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class JourneyDay(
    val day: SeriesReadingDay,
    val first: Boolean,
    val finished: Boolean,
    val daysAway: Int,
    val biggestBinge: Int,
    val rereads: Int,
) {
    val highlight get() = first || finished || daysAway > 0 || biggestBinge > 0 || rereads > 0

    companion object {
        /** Use the full history for runs so switching to another series ends a binge. */
        fun timeline(
            sessions: List<ReadingSession>,
            source: Long,
            url: String,
            finish: FinishedSeries?,
            zone: ZoneId,
        ): List<JourneyDay> {
            fun ReadingSession.belongs() = mangaSource == source && mangaUrl == url
            fun ReadingSession.date() = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate()
            val series = sessions.filter { it.belongs() }.sortedBy { it.startedAt }
            val finishDay = finish?.let { series.find(it::finishedBy)?.date() }
            val seen = mutableSetOf<String>()
            val rereads = series.filter { it.completed && !seen.add(it.chapterUrl) }
                .groupBy { it.date() }.mapValues { (_, rows) -> rows.distinctBy { it.chapterUrl }.size }
            val binges = sittings(sessions).flatMap { it.runs() }.filter { it.first().belongs() }
                .groupBy { it.first().date() }.mapValues { (_, runs) ->
                    runs.maxOf { run -> run.filter { it.completed }.distinctBy { it.chapterUrl }.size }
                }
            val days = SeriesReadingDay.from(series, zone)
            return days.mapIndexed { index, day ->
                val previous = days.getOrNull(index + 1)
                val gap = previous?.let { ChronoUnit.DAYS.between(it.date, day.date).toInt() - 1 } ?: 0
                JourneyDay(
                    day, first = previous == null, finished = day.date == finishDay,
                    daysAway = if (gap >= 7) gap else 0,
                    biggestBinge = binges[day.date] ?: 0,
                    rereads = rereads[day.date] ?: 0,
                )
            }
        }
    }
}
