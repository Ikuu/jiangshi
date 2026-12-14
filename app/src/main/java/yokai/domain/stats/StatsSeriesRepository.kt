package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.domain.manga.models.Manga

/** Series and chapters for the reading stats, looked up for many series at once. */
interface StatsSeriesRepository {
    /** The chapters of each series in [mangaIds], by series ID, leaving out excluded scanlators if [filterScanlators]. */
    suspend fun getChapters(mangaIds: Collection<Long>, filterScanlators: Boolean): Map<Long, List<Chapter>>

    /** The unread chapters of each series in [mangaIds], by series ID, leaving out excluded scanlators if [filterScanlators]. */
    suspend fun getUnreadChapters(mangaIds: Collection<Long>, filterScanlators: Boolean): Map<Long, List<Chapter>>

    /** Series in the database with one of [statuses], such as the ones that have finished publishing. */
    suspend fun getMangaWithStatus(statuses: Collection<Int>): List<Manga>
}
