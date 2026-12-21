package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.domain.manga.models.Manga
import yokai.i18n.MR

/** A read-only projection. Every edition keeps its real manga, chapter ID and page position. */
class UnifiedSeries private constructor(val numbered: List<Row>, val extras: List<Row>) {
    class Edition(val manga: Manga, val chapter: Chapter, val kavita: Boolean) {
        val server get() = if (kavita) MR.strings.kavita else MR.strings.suwayomi
    }

    class Row(val editions: List<Edition>) {
        val read = editions.any { it.chapter.read }
        val preferred = editions.firstOrNull { !it.chapter.read && it.chapter.last_page_read > 0 } ?: editions.first()
    }

    val next = numbered.firstOrNull { !it.read && it.preferred.chapter.last_page_read > 0 }
        ?: numbered.firstOrNull { !it.read }

    /** Only give a reader pages owned by its own source. At a boundary the reader offers a handoff. */
    class Segment(val chapters: List<Chapter>, val next: Edition?)

    fun segment(selectedId: Long, skipRead: Boolean): Segment? {
        val route = numbered.mapNotNull { row ->
            row.editions.find { it.chapter.id == selectedId } ?: row.preferred.takeUnless { skipRead && row.read }
        }
        val pos = route.indexOfFirst { it.chapter.id == selectedId }
        if (pos == -1) return null
        val owner = route[pos].manga.id
        var start = pos
        var end = pos + 1
        while (start > 0 && route[start - 1].manga.id == owner) start--
        while (end < route.size && route[end].manga.id == owner) end++
        return Segment(route.subList(start, end).map { it.chapter }, route.getOrNull(end))
    }

    companion object {
        val EMPTY = UnifiedSeries(emptyList(), emptyList())

        fun merge(kavita: Manga, local: List<Chapter>, suwayomi: Manga, remote: List<Chapter>): UnifiedSeries {
            val editions = local.map { Edition(kavita, it, true) } + remote.map { Edition(suwayomi, it, false) }
            val (numbered, extras) = editions.partition { LinkedSeries.isNumbered(it.chapter) }
            return UnifiedSeries(
                numbered.groupBy { it.chapter.chapter_number }.toSortedMap().values.map(::Row),
                extras.sortedByDescending { it.chapter.source_order }.map { Row(listOf(it)) },
            )
        }
    }
}
