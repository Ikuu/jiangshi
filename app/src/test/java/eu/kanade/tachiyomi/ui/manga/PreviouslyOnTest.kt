package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.History
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.data.database.models.resolveReadingMode
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.ui.reader.settings.PageLayout
import eu.kanade.tachiyomi.ui.reader.settings.ReadingModeType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class PreviouslyOnTest {
    @Test
    fun `the last three pages stop at the saved index without changing progress`() {
        val chapter = Chapter.create().apply { last_page_read = 5 }
        assertEquals(3..5, PreviouslyOn.pages(chapter, 18))
        assertEquals(0..1, PreviouslyOn.pages(chapter, 2))
        assertEquals(5, chapter.last_page_read)
        assertEquals(false, chapter.read)
        assertEquals(IntRange.EMPTY, PreviouslyOn.pages(chapter, 0))
    }

    @Test
    fun `a finished spread includes its second page and a reread stops where it was left`() {
        val chapter = Chapter.create().apply { read = true; pages_left = 2; last_page_read = 8 }
        assertEquals(7..9, PreviouslyOn.pages(chapter, 10))
        chapter.pages_left = 9
        chapter.last_page_read = 1
        assertEquals(0..1, PreviouslyOn.pages(chapter, 10))
    }

    @Test
    fun `only actual visits to available chapters with progress count`() {
        val chapter = Chapter.create().apply { id = 1; pages_left = 10 }
        val marked = Chapter.create().apply { id = 2; read = true }
        val history = listOf(History.mapper(1, 1, 100, 10), History.mapper(2, 3, 200, 10))
        assertSame(chapter, PreviouslyOn.lastChapter(history, listOf(marked, chapter)))
        assertEquals(0..0, PreviouslyOn.pages(chapter, 10))
        assertNull(PreviouslyOn.lastChapter(history, listOf(marked)))
        assertNull(PreviouslyOn.lastChapter(emptyList(), listOf(chapter)))
    }

    @Test
    fun `series flags override the source default without changing orientation or persisting a mode`() {
        val series = Manga.create("test", "Title")
        val rtl = ReadingModeType.RIGHT_TO_LEFT.flagValue
        val ltr = ReadingModeType.LEFT_TO_RIGHT.flagValue
        series.viewer_flags = 16 or rtl
        val choice = series.resolveReadingMode(ltr) { error("Explicit mode must skip detection") }
        assertEquals(rtl, choice.effective)
        assertNull(choice.initialFlags)
        assertEquals(16 or rtl, series.viewer_flags)
        series.viewer_flags = 16
        assertEquals(ltr, series.resolveReadingMode(ltr) { error("Use source default") }.effective)
        assertEquals(rtl, series.resolveReadingMode(rtl) { error("Use global default") }.effective)
    }

    @Test
    fun `first open follows reader detection without saving anything in preview`() {
        val series = Manga.create("test", "Title")
        val rtl = ReadingModeType.RIGHT_TO_LEFT.flagValue
        val ltr = ReadingModeType.LEFT_TO_RIGHT.flagValue
        val vertical = ReadingModeType.VERTICAL.flagValue
        val strip = ReadingModeType.LONG_STRIP.flagValue
        assertEquals(ltr, series.resolveReadingMode(rtl) { ltr }.effective)
        val inherited = series.resolveReadingMode(vertical) { ltr }
        assertEquals(vertical, inherited.effective)
        assertEquals(0, inherited.initialFlags)
        assertEquals(strip, series.resolveReadingMode(ltr) { strip }.effective)
        assertEquals(rtl, series.resolveReadingMode(rtl) { 0 }.effective)
        assertEquals(-1, series.viewer_flags)
    }

    @Test
    fun `inverting a spread does not change navigation direction`() {
        val manga = PreviewLayout(ReadingModeType.RIGHT_TO_LEFT, PageLayout.DOUBLE_PAGES, false)
        val comic = manga.copy(mode = ReadingModeType.LEFT_TO_RIGHT)
        assertEquals(true, manga.rtl)
        assertEquals(true, manga.rightPageFirst)
        assertEquals(false, comic.rtl)
        assertEquals(false, comic.rightPageFirst)
        assertEquals(false, manga.copy(invert = true).rightPageFirst)
        assertEquals(true, manga.copy(invert = true).rtl)
        assertEquals(true, comic.copy(invert = true, layout = PageLayout.SPLIT_PAGES).rightPageFirst)
    }

    @Test
    fun `spread pairing respects the preview bounds and leaves wide pages alone`() {
        val layout = PreviewLayout(ReadingModeType.RIGHT_TO_LEFT, PageLayout.DOUBLE_PAGES, false)
        assertEquals(listOf(1..1, 2..3), layout.spreads(1..3) { false })
        assertEquals(listOf(2..3, 4..4), layout.spreads(2..4) { false })
        assertEquals(listOf(2..2, 3..3, 4..4), layout.spreads(2..4) { it == 3 })
        assertEquals(listOf(0..0, 1..2), layout.spreads(0..2) { it == 0 })
        assertEquals(listOf(3..3), layout.spreads(3..3) { error("No adjacent page") })
        assertEquals(listOf(0..0, 1..1), layout.copy(layout = PageLayout.SINGLE_PAGE).spreads(0..1) { false })
    }

    @Test
    fun `only long strip and continuous vertical use scrolling`() {
        val scrolling = ReadingModeType.entries.filter { PreviewLayout(it, PageLayout.SINGLE_PAGE, false).continuous }
        assertEquals(listOf(ReadingModeType.LONG_STRIP, ReadingModeType.CONTINUOUS_VERTICAL), scrolling)
    }
}
