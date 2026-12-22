package eu.kanade.tachiyomi.data.track.kavita

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KavitaVolumesTest {
    private fun volume(number: Int, vararg chapters: ChapterDto) = VolumeDto(
        id = number, number = number, minNumber = number.toFloat(), name = "$number", pages = 0, pagesRead = 0,
        lastModified = "", created = "", seriesId = 1, chapters = chapters.toList(),
    )

    private fun chapter(number: String, id: Int = 1, pages: Int = 20, pagesRead: Int = 0, special: Boolean = false) =
        ChapterDto(id = id, number = number, pages = pages, pagesRead = pagesRead, isSpecial = special)

    @Test
    fun `whole volumes are counted, however the server numbers them`() {
        assertEquals(3, KavitaApi.totalChapters((1..3).map { volume(it, chapter("-100000")) }))
        assertEquals(3, KavitaApi.totalChapters((1..3).map { volume(it, chapter("0")) }))
    }

    @Test
    fun `the highest chapter number is used when there are chapters`() {
        val volumes = listOf(
            volume(1, chapter("-100000")),
            volume(3, chapter("13"), chapter("18.5")),
            volume(-100_000, chapter("20")),
        )
        assertEquals(20, KavitaApi.totalChapters(volumes))
    }

    @Test
    fun `specials and empty volumes aren't counted`() {
        val volumes = listOf(
            volume(1, chapter("-100000")),
            volume(2),
            volume(-100_000, chapter("-100000", special = true)),
            volume(100_000, chapter("-100000", special = true), chapter("99", special = true)),
        )
        assertEquals(1, KavitaApi.totalChapters(volumes))
        assertEquals(0, KavitaApi.totalChapters(emptyList()))
    }

    @Test
    fun `only finished chapters count as read`() {
        val volumes = listOf(
            volume(1, chapter("14", id = 14, pagesRead = 20), chapter("15", id = 15)),
            volume(2, chapter("17", id = 17, pagesRead = 3), chapter("18", id = 18, pages = 0)),
        )
        assertEquals(setOf(14), KavitaApi.readChapterIds(volumes))
    }
}
