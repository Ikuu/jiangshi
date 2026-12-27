package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.ui.reader.viewer.PanelDetector.Panel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PanelDetectorTest {
    /** A page of [paper] with panels drawn on it. */
    private class Page(val width: Int = 400, val height: Int = 600, paper: Int = 255) {
        val pixels = IntArray(width * height) { paper }

        fun fill(panel: Panel, brightness: Int = 120) = apply {
            for (y in panel.top until panel.bottom) for (x in panel.left until panel.right) pixels[y * width + x] = brightness
        }

        /** An empty panel, with only its border drawn */
        fun outline(panel: Panel) = fill(panel, 0).fill(Panel(panel.left + 2, panel.top + 2, panel.right - 2, panel.bottom - 2), 255)

        fun detect(rightToLeft: Boolean = false, spread: Boolean = false) =
            PanelDetector.detect(pixels, width, height, rightToLeft, spread)
    }

    private val top = Panel(20, 20, 380, 200)
    private val left = Panel(20, 210, 195, 400)
    private val right = Panel(205, 210, 380, 400)
    private val bottom = Panel(20, 410, 380, 580)

    private fun Page.fillAll() = apply { listOf(top, left, right, bottom).forEach { fill(it) } }

    @Test
    fun `panels are read by row, then across in the reading direction`() {
        assertEquals(listOf(top, left, right, bottom), Page().fillAll().detect())
        assertEquals(listOf(top, right, left, bottom), Page().fillAll().detect(rightToLeft = true))
    }

    @Test
    fun `a tall panel beside two stacked ones is read as a column`() {
        val tall = Panel(20, 20, 195, 580)
        val upper = Panel(205, 20, 380, 290)
        val lower = Panel(205, 300, 380, 580)
        assertEquals(listOf(tall, upper, lower), Page().fill(tall).fill(upper).fill(lower).detect())
        assertEquals(listOf(upper, lower, tall), Page().fill(tall).fill(upper).fill(lower).detect(rightToLeft = true))
    }

    @Test
    fun `black gutters work too`() {
        assertEquals(listOf(top, left, right, bottom), Page(paper = 0).fillAll().detect())
    }

    @Test
    fun `an empty panel isn't mistaken for a gutter`() {
        val page = Page()
        listOf(top, left, right, bottom).forEach { page.outline(it) }
        assertEquals(listOf(top, left, right, bottom), page.detect())
    }

    @Test
    fun `a speech bubble's tail crossing a gutter doesn't join the panels`() {
        val page = Page().fillAll().fill(Panel(100, 200, 103, 210), 0)
        assertEquals(4, page.detect().size)
    }

    @Test
    fun `a full page picture has no panels`() {
        assertTrue(Page().fill(Panel(0, 0, 400, 600)).detect().isEmpty())
        assertTrue(Page().fill(Panel(20, 20, 380, 580)).detect().isEmpty())
        assertTrue(Page().detect().isEmpty())
    }

    @Test
    fun `a page number is left out and a caption joins its panel`() {
        val page = Page().fillAll().fill(Panel(195, 588, 205, 594), 0)
        assertEquals(listOf(top, left, right, bottom), page.detect())

        val caption = Panel(20, 20, 380, 40)
        val below = Panel(20, 46, 380, 300)
        val last = Panel(20, 310, 380, 580)
        assertEquals(listOf(Panel(20, 20, 380, 300), last), Page().fill(caption).fill(below).fill(last).detect())
    }

    @Test
    fun `each page of a spread is read by itself`() {
        val page = Page(width = 800)
        val shifted = listOf(top, left, right, bottom).map { it.copy(left = it.left + 400, right = it.right + 400) }
        (listOf(top, left, right, bottom) + shifted).forEach { page.fill(it) }
        assertEquals(listOf(top, left, right, bottom) + shifted, page.detect(spread = true))
        val mangaOrder = page.detect(rightToLeft = true, spread = true)
        assertEquals(shifted[0], mangaOrder[0])
        assertEquals(top, mangaOrder[4])
        assertEquals(8, mangaOrder.size)
    }

    @Test
    fun `text on a black page isn't cut up`() {
        val page = Page(paper = 0)
        // Big lettering with a gap in it, crossed by one thin stroke
        page.fill(Panel(20, 20, 195, 220), 200).fill(Panel(205, 20, 380, 220), 200).fill(Panel(195, 100, 205, 101), 200)
        page.fill(Panel(0, 230, 400, 600))
        assertTrue(page.detect().none { it.right == 195 })
    }

    @Test
    fun `a line down the edge of a scan isn't part of a panel`() {
        val page = Page(paper = 0).fillAll().fill(Panel(396, 0, 399, 600), 255)
        assertEquals(listOf(top, left, right, bottom), page.detect())
    }
}
