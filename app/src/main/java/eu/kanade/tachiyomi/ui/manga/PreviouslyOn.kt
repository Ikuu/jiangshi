package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.History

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
