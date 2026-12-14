package yokai.data.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.mapper
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.util.system.toInt
import yokai.data.DatabaseHandler
import yokai.domain.stats.StatsSeriesRepository

class StatsSeriesRepositoryImpl(private val handler: DatabaseHandler) : StatsSeriesRepository {
    override suspend fun getChapters(mangaIds: Collection<Long>, filterScanlators: Boolean): Map<Long, List<Chapter>> =
        chunked(mangaIds) { ids ->
            handler.awaitList {
                statsQueries.chaptersByMangaIds(ids, filterScanlators.toInt().toLong(), Chapter::mapper)
            }
        }.groupBy { it.manga_id!! }

    override suspend fun getUnreadChapters(mangaIds: Collection<Long>, filterScanlators: Boolean): Map<Long, List<Chapter>> =
        chunked(mangaIds) { ids ->
            handler.awaitList {
                statsQueries.unreadChaptersByMangaIds(ids, filterScanlators.toInt().toLong(), Chapter::mapper)
            }
        }.groupBy { it.manga_id!! }

    override suspend fun getMangaWithStatus(statuses: Collection<Int>): List<Manga> =
        handler.awaitList { statsQueries.mangasWithStatus(statuses.map { it.toLong() }, Manga::mapper) }

    /** Runs [query] on [ids] a batch at a time, keeping under SQLite's limit on the number of query parameters. */
    private suspend fun <T> chunked(ids: Collection<Long>, query: suspend (List<Long>) -> List<T>): List<T> =
        ids.distinct().chunked(MAX_IDS).flatMap { query(it) }

    private companion object {
        const val MAX_IDS = 500
    }
}
