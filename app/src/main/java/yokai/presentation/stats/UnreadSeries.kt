package yokai.presentation.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.database.models.seriesType
import eu.kanade.tachiyomi.data.track.kavita.KavitaApi
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.util.chapter.ChapterSort
import yokai.domain.stats.Pace
import yokai.domain.stats.ReadingCategory
import yokai.domain.stats.ReadingPace
import yokai.domain.stats.ReadingSession
import yokai.domain.stats.UnreadEntry
import yokai.presentation.stats.StatsScreenModel.SeriesKey

/** A series in the library with something left to read, and how long that should take. */
internal class UnreadSeries(
    val item: LibraryManga,
    /** Unread chapters in reading order, with only one of each from different scanlators. */
    val chapters: List<Chapter>,
    private val pace: Pace,
    /** Pages in each entry, by Kavita chapter ID, where the server has said. */
    private val pages: Map<Int, Int>?,
) {
    /** Time to read [chapters], or null if there are none or there's too little reading to know a pace. */
    fun timeLeft(chapters: List<Chapter> = this.chapters): Long? = pace.timeLeft(
        chapters.map { UnreadEntry.of(it.last_page_read, it.pages_left, pages?.get(KavitaApi.chapterId(it.url))) },
    )

    companion object {
        /** The series in [library] with unread chapters, each at its own pace, going by pages where they're known. */
        fun from(
            library: List<LibraryManga>,
            unreadChapters: Map<Long, List<Chapter>>,
            sessions: List<ReadingSession>,
            kavitaPages: Map<SeriesKey, Map<Int, Int>>,
            sourceManager: SourceManager,
        ): List<UnreadSeries> {
            val sessionsBySeries = sessions.groupBy { SeriesKey(it.mangaSource, it.mangaUrl) }
            val fallbacks = ReadingPace.Fallbacks(sessions)
            return library.filter { it.unread > 0 }.map { item ->
                val manga = item.manga
                val key = SeriesKey(manga.source, manga.url)
                val category = ReadingCategory.of(manga.seriesType(sourceManager = sourceManager))
                UnreadSeries(
                    item = item,
                    chapters = unreadChapters[manga.id].orEmpty()
                        .sortedWith(ChapterSort(manga).sortComparator(ignoreAsc = true))
                        .distinctBy { if (it.chapter_number >= 0f) it.chapter_number.toString() else it.url },
                    pace = ReadingPace.forSeries(sessionsBySeries[key].orEmpty(), category, fallbacks),
                    pages = kavitaPages[key],
                )
            }
        }
    }
}
