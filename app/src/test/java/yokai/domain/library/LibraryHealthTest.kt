package yokai.domain.library

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LibraryHealthTest {
    private fun entry(id: Long, title: String) = LibraryManga(
        Manga.create("/$id", title).apply { this.id = id; status = SManga.ONGOING },
    )

    private fun chapter(number: Float, title: String = "Ch. $number") =
        Chapter.create().apply { name = title; chapter_number = number }

    @Test
    fun `only internal gaps between numbered chapters are flagged`() {
        val chapters = listOf(
            chapter(8f), chapter(5f), chapter(5f), chapter(2f), chapter(3.5f), chapter(-1f),
            chapter(6f, "Volume 6"), chapter(1f, "Extra"), chapter(11f).apply { scanlator = "Special" },
        )
        assertEquals(listOf(3..4, 6..7), LibraryHealth.gaps(chapters))
        assertEquals(listOf(2..999999), LibraryHealth.gaps(listOf(chapter(1f), chapter(1000000f))))
    }

    @Test
    fun `title comparisons ignore category repeats casing whitespace and linked pairs`() = runBlocking {
        val a = entry(1, "Summer Rain")
        val b = entry(2, " SUMMER  RAIN ")
        val c = entry(3, "Summer rain!")
        val rows = listOf(a, a, b, c, c)
        assertEquals(setOf(1L, 2L), LibraryHealth.duplicates(rows) { null })
        assertEquals(emptySet<Long>(), LibraryHealth.duplicates(rows) { 2L })
        assertEquals(setOf(1L, 2L, 4L), LibraryHealth.duplicates(rows + entry(4, "Summer rain")) { 2L })
    }

    @Test
    fun `quiet means six calendar months since the last addition to an ongoing series`() {
        val zone = ZoneId.of("Europe/London")
        val today = LocalDate.of(2026, 12, 29)
        val row = entry(1, "Series")
        fun issues() = LibraryHealth.issues(row, false, false, emptyList(), emptyList(), today, zone)
        assertEquals(setOf(LibraryIssue.EMPTY), issues())
        row.totalChapters = 3
        assertEquals(emptySet<LibraryIssue>(), issues())
        row.lastFetch = today.minusMonths(6).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        assertEquals(setOf(LibraryIssue.QUIET), issues())
        row.manga.status = SManga.COMPLETED
        assertEquals(emptySet<LibraryIssue>(), issues())
        assertEquals(
            setOf(LibraryIssue.MISSING_SOURCE, LibraryIssue.DUPLICATE, LibraryIssue.GAPS, LibraryIssue.DOWNLOADS),
            LibraryHealth.issues(row, true, true, listOf(2..2), listOf(chapter(1f)), today, zone),
        )
    }
}
