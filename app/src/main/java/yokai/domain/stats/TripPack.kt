package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.domain.manga.models.Manga

/** An unread chapter with how long it should take to read. */
data class TripChapter(val chapter: Chapter, val duration: Long)

/** The unread chapters of a series, in reading order. */
data class TripSeries(
    val manga: Manga,
    /** 0 for a series that hasn't been started */
    val lastRead: Long,
    val chapters: List<TripChapter>,
) {
    val duration get() = chapters.sumOf { it.duration }
}

/** Picks what to take along for a given time, such as a flight, from the series being read. */
object TripPack {

    /** How many series to pick from at a time, so a trip has some variety without starting on everything at once */
    private const val SERIES_AT_ONCE = 4

    /**
     * Next chapters that together take no longer than [time]. Goes round the series read most recently, taking the
     * next chapter from each in turn. When one runs out, the next most recent takes its place, and ones not started
     * only come in once there's nothing else. A series never skips a chapter: once its next one doesn't fit, it's done.
     */
    fun pack(series: List<TripSeries>, time: Long): List<TripSeries> {
        val order = series.sortedWith(compareByDescending<TripSeries> { it.lastRead }.thenBy { it.manga.title })
        val (started, unstarted) = order.partition { it.lastRead > 0 }.let { (a, b) -> ArrayDeque(a) to ArrayDeque(b) }
        val taken = mutableMapOf<TripSeries, Int>()
        val open = mutableListOf<TripSeries>()
        var left = time
        while (true) {
            while (open.size < SERIES_AT_ONCE && started.isNotEmpty()) open += started.removeFirst()
            if (open.isEmpty()) {
                while (open.size < SERIES_AT_ONCE && unstarted.isNotEmpty()) open += unstarted.removeFirst()
            }
            if (open.isEmpty()) break
            open.retainAll { candidate ->
                val count = taken[candidate] ?: 0
                val next = candidate.chapters.getOrNull(count)
                if (next == null || next.duration > left) return@retainAll false
                left -= next.duration
                taken[candidate] = count + 1
                true
            }
        }
        return order.mapNotNull { item -> taken[item]?.let { item.copy(chapters = item.chapters.take(it)) } }
    }
}
