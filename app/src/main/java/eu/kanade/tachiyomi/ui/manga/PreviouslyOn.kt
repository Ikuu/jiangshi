package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.History
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.reader.settings.PageLayout
import eu.kanade.tachiyomi.ui.reader.settings.ReadingModeType

internal object PreviouslyOn {
    /** History records actual visits. Server marks alone say nothing about what was last seen here. */
    fun lastChapter(history: List<History>, chapters: List<Chapter>): Chapter? {
        val visits = history.filter { it.last_read > 0 }.associate { it.chapter_id to it.last_read }
        return chapters.filter { it.id in visits && (it.read || it.pages_left > 0 || it.last_page_read > 0) }
            .maxByOrNull { visits.getValue(it.id!!) }
    }

    fun pages(chapter: Chapter, count: Int): IntRange {
        if (count <= 0) return IntRange.EMPTY
        val last = when {
            chapter.read && chapter.pages_left <= 2 -> count - 1
            chapter.last_page_read > 0 || chapter.pages_left > 0 -> chapter.last_page_read.coerceIn(0, count - 1)
            else -> return IntRange.EMPTY
        }
        return maxOf(0, last - 2)..last
    }
}

/** Indices stay in reading order. Direction changes the placement of the art, never the art itself. */
internal data class PreviewLayout(
    val mode: ReadingModeType,
    val layout: PageLayout,
    val invert: Boolean,
    val sidePadding: Int = 0,
) {
    val rtl = mode == ReadingModeType.RIGHT_TO_LEFT
    val rightPageFirst = rtl.xor(invert)
    val continuous = ReadingModeType.isWebtoonType(mode.flagValue)

    /** Never fetch a neighbour outside the preview just to complete a spread. */
    fun spreads(range: IntRange, wide: (Int) -> Boolean): List<IntRange> = buildList {
        var index = range.first
        var startPair = index % 2 == 0
        while (index <= range.last) {
            val pair = layout == PageLayout.DOUBLE_PAGES && startPair && index < range.last &&
                !wide(index) && !wide(index + 1)
            val last = if (pair) index + 1 else index
            add(index..last)
            index = last + 1
            startPair = true
        }
    }

    companion object {
        fun forReader(mode: ReadingModeType, preferences: PreferencesHelper, landscape: Boolean): PreviewLayout {
            if (ReadingModeType.isWebtoonType(mode.flagValue)) {
                val split = preferences.webtoonPageLayout().get() == PageLayout.SPLIT_PAGES.webtoonValue
                return PreviewLayout(
                    mode,
                    if (split) PageLayout.SPLIT_PAGES else PageLayout.SINGLE_PAGE,
                    preferences.webtoonInvertDoublePages().get(),
                    preferences.webtoonSidePadding().get(),
                )
            }
            val layout = PageLayout.fromPreference(preferences.pageLayout().get())
            return PreviewLayout(
                if (mode == ReadingModeType.DEFAULT) ReadingModeType.RIGHT_TO_LEFT else mode,
                when {
                    layout != PageLayout.AUTOMATIC -> layout
                    landscape -> PageLayout.DOUBLE_PAGES
                    preferences.automaticSplitsPage().get() -> PageLayout.SPLIT_PAGES
                    else -> PageLayout.SINGLE_PAGE
                },
                preferences.invertDoublePages().get(),
            )
        }
    }
}
