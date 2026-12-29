package yokai.domain.library

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.track.LinkedSeries
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import java.time.LocalDate
import java.time.ZoneId

enum class LibraryIssue { MISSING_SOURCE, EMPTY, GAPS, DUPLICATE, DOWNLOADS, QUIET }

data class HealthFinding(
    val manga: Manga,
    val sourceName: String,
    val issues: Set<LibraryIssue>,
    val gaps: List<IntRange>,
    val downloads: List<Chapter>,
)

object LibraryHealth {
    private val whitespace = Regex("\\s+")

    /** Repeated category rows and intentionally linked editions aren't duplicates. */
    suspend fun duplicates(library: List<LibraryManga>, linkedTo: suspend (Long) -> Long?): Set<Long> {
        val matches = mutableSetOf<Long>()
        val groups = library.groupBy { it.manga.title.trim().lowercase().replace(whitespace, " ") }
        for ((title, rows) in groups) {
            if (title.isBlank()) continue
            val ids = rows.mapNotNull { it.manga.id }.distinct()
            if (ids.size > 2 || (ids.size == 2 && linkedTo(ids.first()) != ids.last())) matches.addAll(ids)
        }
        return matches
    }

    /** Only gaps between two whole numbers. Never infer missing beginnings or expand a large range. */
    fun gaps(chapters: List<Chapter>): List<IntRange> = chapters.asSequence()
        .filter { LinkedSeries.isNumbered(it) && it.chapter_number % 1f == 0f && it.name.any(Char::isDigit) }
        .map { it.chapter_number.toInt() }
        .distinct().sorted().zipWithNext { left, right ->
            if (right - left > 1) (left + 1) until right else null
        }.filterNotNull().toList()

    fun issues(
        row: LibraryManga,
        missingSource: Boolean,
        duplicate: Boolean,
        gaps: List<IntRange>,
        downloads: List<Chapter>,
        today: LocalDate,
        zone: ZoneId,
    ) = buildSet {
        if (missingSource) add(LibraryIssue.MISSING_SOURCE)
        if (row.totalChapters == 0) add(LibraryIssue.EMPTY)
        if (gaps.isNotEmpty()) add(LibraryIssue.GAPS)
        if (duplicate) add(LibraryIssue.DUPLICATE)
        if (downloads.isNotEmpty()) add(LibraryIssue.DOWNLOADS)
        val cutoff = today.minusMonths(6).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        if (row.manga.status == SManga.ONGOING && row.totalChapters > 0 && row.lastFetch in 1 until cutoff) {
            add(LibraryIssue.QUIET)
        }
    }
}
