package eu.kanade.tachiyomi.ui.reader.viewer

import kotlin.math.max
import kotlin.math.min

/**
 * Finds the panels on a page by its gutters: the plain strips between them. It cuts the page into rows wherever a
 * gutter goes all the way across, then each row into columns, and so on. Panels without a straight gutter between them
 * stay together as one, and a page where nothing useful is found has none, so it's shown whole.
 */
object PanelDetector {

    data class Panel(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        internal val area get() = width.toLong() * height

        internal fun union(other: Panel) =
            Panel(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))
    }

    /**
     * The panels in reading order. [luminance] is the brightness of each pixel, from 0 to 255, row by row. A few hundred
     * pixels each way is enough. [rightToLeft] is for manga. A [spread] of two pages is read one page at a time.
     */
    fun detect(
        luminance: IntArray,
        width: Int,
        height: Int,
        rightToLeft: Boolean,
        spread: Boolean = false,
        rightPageFirst: Boolean = rightToLeft,
    ): List<Panel> {
        if (width < MIN_SIZE || height < MIN_SIZE) return emptyList()
        val page = Panel(0, 0, width, height)
        val pages = if (spread) {
            listOf(page.copy(right = width / 2), page.copy(left = width / 2)).let { if (rightPageFirst) it.reversed() else it }
        } else {
            listOf(page)
        }
        val panels = pages.flatMap { part ->
            // Most gutters are white. Black ones are only looked for without any, and nothing may cross them, as dark
            // scenes look like them
            Finder(luminance, width, part, rightToLeft, crossing = 0.01) { it >= WHITE }.find()
                ?: Finder(luminance, width, part, rightToLeft, crossing = 0.0) { it <= BLACK }.find()
                ?: listOf(part)
        }
        return if (panels.size > pages.size) panels else emptyList()
    }

    private class Finder(
        private val luminance: IntArray,
        private val stride: Int,
        private val page: Panel,
        private val rightToLeft: Boolean,
        private val crossing: Double,
        private val isGutter: (Int) -> Boolean,
    ) {
        private val minGutter = max(2, min(page.width, page.height) / 200)

        /** The panels, or null if there's only one or they'd miss too much of the page. */
        fun find(): List<Panel>? {
            val whole = trim(page) ?: return null
            val panels = joinSmall(cut(whole))
            if (panels.size !in 2..MAX_PANELS) return null
            if (panels.sumOf { it.area } < page.area * MIN_COVERAGE) return null
            return panels
        }

        private fun cut(area: Panel): List<Panel> {
            val rows = split(area, rows = true)
            if (rows.size > 1) return rows.flatMap(::cut)
            val columns = split(area, rows = false)
            if (columns.size > 1) return (if (rightToLeft) columns.reversed() else columns).flatMap(::cut)
            return listOf(area)
        }

        private fun split(area: Panel, rows: Boolean): List<Panel> {
            val start = if (rows) area.top else area.left
            val end = if (rows) area.bottom else area.right
            val parts = mutableListOf<Panel>()
            var partStart = start
            var gutterStart = -1
            for (line in start..end) {
                if (line < end && isBlank(area, line, rows)) {
                    if (gutterStart == -1) gutterStart = line
                    continue
                }
                if (gutterStart != -1 && line < end && line - gutterStart >= minGutter && gutterStart > partStart) {
                    parts += part(area, partStart, gutterStart, rows)
                    partStart = line
                }
                gutterStart = -1
            }
            parts += part(area, partStart, end, rows)
            return if (parts.size > 1) parts.mapNotNull(::trim) else listOf(area)
        }

        private fun part(area: Panel, from: Int, to: Int, rows: Boolean) =
            if (rows) area.copy(top = from, bottom = to) else area.copy(left = from, right = to)

        /** Takes off the blank edges. Null if there's nothing else. */
        private fun trim(area: Panel): Panel? {
            var (left, top, right, bottom) = area
            while (top < bottom && isBlank(Panel(left, top, right, bottom), top, true)) top++
            while (bottom > top && isBlank(Panel(left, top, right, bottom), bottom - 1, true)) bottom--
            while (left < right && isBlank(Panel(left, top, right, bottom), left, false)) left++
            while (right > left && isBlank(Panel(left, top, right, bottom), right - 1, false)) right--
            return Panel(left, top, right, bottom).takeIf { it.width > 0 && it.height > 0 }
        }

        /**
         * Whether a row or column is gutter all the way. A speech bubble's edge may cross it, but not the ends: a line
         * inside a panel meets the panel's border there, however empty the panel is.
         */
        private fun isBlank(area: Panel, line: Int, row: Boolean): Boolean {
            val from = if (row) area.left else area.top
            val to = if (row) area.right else area.bottom
            val length = to - from
            val ends = max(2, length / 60)
            val allowed = (length * crossing).toInt()
            var other = 0
            for (i in from until to) {
                val pixel = if (row) luminance[line * stride + i] else luminance[i * stride + line]
                if (isGutter(pixel)) continue
                if (i - from < ends || to - i <= ends) return false
                if (++other > allowed) return false
            }
            return true
        }

        /**
         * Page numbers, specks and lines along a scan's edge are left out, and captions and other small pieces join the
         * panel they're closest to.
         */
        private fun joinSmall(found: List<Panel>): List<Panel> {
            val panels = found.filter {
                it.area >= page.area * SPECK && it.width >= page.width * LINE && it.height >= page.height * LINE
            }.toMutableList()
            while (panels.size > 1) {
                val index = panels.indices.firstOrNull { isSmall(panels[it]) } ?: break
                val small = panels[index]
                val neighbour = listOf(index - 1, index + 1).filter { it in panels.indices }
                    .minBy { panels[it].union(small).area - panels[it].area }
                panels[neighbour] = panels[neighbour].union(small)
                panels.removeAt(index)
            }
            return panels
        }

        private fun isSmall(panel: Panel) =
            panel.width < page.width * MIN_SIDE || panel.height < page.height * MIN_SIDE || panel.area < page.area * MIN_AREA
    }

    private const val WHITE = 225
    private const val BLACK = 12
    private const val MIN_SIZE = 50
    private const val MAX_PANELS = 20
    private const val MIN_COVERAGE = 0.5
    private const val SPECK = 0.002
    private const val LINE = 0.015
    private const val MIN_SIDE = 0.07
    private const val MIN_AREA = 0.015
}
