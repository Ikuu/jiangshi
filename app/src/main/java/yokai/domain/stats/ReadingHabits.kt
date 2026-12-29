package yokai.domain.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A sitting may span chapters and series. A binge is a run of one series within a sitting. */
data class ReadingHabits(
    val sittings: Int,
    val medianDuration: Long,
    val favouriteBinge: Pair<String, Int>?,
) {
    companion object {
        fun calculate(sessions: List<ReadingSession>): ReadingHabits {
            val durations = mutableListOf<Long>()
            val binges = mutableMapOf<Pair<Long, String>, Pair<String, Int>>()
            for (sitting in sittings(sessions)) {
                durations += sitting.sumOf { it.duration }
                for (run in sitting.runs()) {
                    val first = run.first()
                    val key = first.mangaSource to first.mangaUrl
                    binges[key] = first.mangaTitle to (binges[key]?.second ?: 0) + 1
                }
            }
            durations.sort()
            val n = durations.size
            val median = if (n == 0) 0L else (durations[(n - 1) / 2] + durations[n / 2]) / 2
            return ReadingHabits(n, median, binges.values.maxByOrNull { it.second })
        }
    }
}

data class SeriesRecord(val title: String, val date: LocalDate, val value: Long)

data class SeriesRecords(
    val longestBinge: SeriesRecord?,
    val mostInDay: SeriesRecord?,
    val quickestFinish: SeriesRecord?,
    val longestRunning: SeriesRecord?,
) {
    companion object {
        fun calculate(sessions: List<ReadingSession>, finished: List<FinishedSeries>, zone: ZoneId): SeriesRecords {
            fun day(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
            val longest = sittings(sessions).flatMap { it.runs() }
                .map { SeriesRecord(it.first().mangaTitle, day(it.first().startedAt), it.sumOf { row -> row.duration }) }
                .maxByOrNull { it.value }
            val bySeries = sessions.groupBy { it.mangaSource to it.mangaUrl }
            val most = bySeries.values.asSequence().flatMap { series ->
                series.filter { it.completed }.groupBy { day(it.startedAt) }.map { (date, rows) ->
                    SeriesRecord(rows.first().mangaTitle, date, rows.distinctBy { it.chapterUrl }.size.toLong())
                }
            }.maxByOrNull { it.value }
            val quickest = finished.mapNotNull { finish ->
                val series = bySeries[finish.mangaSource to finish.mangaUrl] ?: return@mapNotNull null
                val elapsed = finish.finishedAt - series.minOf { it.startedAt }
                if (elapsed <= 0) return@mapNotNull null
                SeriesRecord(finish.title, day(finish.finishedAt), elapsed)
            }.minByOrNull { it.value }
            val longestRunning = bySeries.values.mapNotNull { series ->
                val start = day(series.minOf { it.startedAt })
                val last = day(series.maxOf { it.startedAt })
                if (start == last) return@mapNotNull null
                SeriesRecord(series.first().mangaTitle, last, ChronoUnit.DAYS.between(start, last) + 1)
            }.maxByOrNull { it.value }
            return SeriesRecords(longest, most, quickest, longestRunning)
        }
    }
}

internal fun sittings(sessions: List<ReadingSession>) = sequence {
    val ordered = sessions.sortedBy { it.startedAt }
    var start = 0
    var end = 0L
    ordered.forEachIndexed { index, session ->
        if (index > 0 && session.startedAt - end > ReadingSession.MERGE_GAP) {
            yield(ordered.subList(start, index))
            start = index
        }
        end = maxOf(end, session.endedAt)
    }
    if (ordered.isNotEmpty()) yield(ordered.subList(start, ordered.size))
}

private fun ReadingSession.sameSeries(other: ReadingSession) =
    mangaSource == other.mangaSource && mangaUrl == other.mangaUrl

internal fun List<ReadingSession>.runs() = sequence {
    var start = 0
    for (end in 1..size) {
        if (end < size && this@runs[end].sameSeries(this@runs[start])) continue
        val run = subList(start, end)
        start = end
        val first = run.firstOrNull { it.completed } ?: continue
        if (run.any { it.completed && it.chapterUrl != first.chapterUrl }) yield(run)
    }
}
