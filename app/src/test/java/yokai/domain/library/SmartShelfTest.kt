package yokai.domain.library

import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import java.time.LocalDate
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SmartShelfTest {
    private val zone = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2026, 12, 21)
    private fun entry(read: Int, unread: Int, date: LocalDate? = null, status: Int = SManga.COMPLETED) =
        LibraryManga(
            Manga.create("series", "Series").apply { this.status = status },
            read = read, unread = unread, totalChapters = read + unread,
            lastRead = date?.atTime(23, 59)?.atZone(zone)?.toInstant()?.toEpochMilli() ?: 0,
        )

    @Test
    fun `nearly finished requires a started finished publication with chapters remaining`() {
        val few = entry(2, 3)
        val last = entry(4, 1)
        val list = listOf(few, entry(1, 4), entry(0, 3), entry(4, 0), entry(8, 1, status = SManga.ONGOING), last)
        assertEquals(listOf(last, few), SmartShelf.NEARLY_FINISHED.select(list, today, zone))
    }

    @Test
    fun `binge threshold includes a new series`() {
        val five = entry(0, 5)
        val six = entry(1, 6)
        assertEquals(listOf(six, five), SmartShelf.BINGE.select(listOf(five, six, entry(10, 4)), today, zone))
    }

    @Test
    fun `time shelves honour local days and ignore missing history`() {
        val paused = entry(1, 3, today.minusDays(30))
        val older = entry(3, 1, today.minusMonths(6))
        val list = listOf(paused, older, entry(2, 2), entry(1, 3, today.minusDays(29)), entry(1, 0, today.minusYears(1)))
        assertEquals(listOf(older, paused), SmartShelf.PAUSED.select(list, today, zone))
        assertEquals(listOf(older), SmartShelf.SIX_MONTHS.select(list, today, zone))
    }
}
