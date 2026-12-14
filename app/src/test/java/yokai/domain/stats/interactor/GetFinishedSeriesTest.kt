package yokai.domain.stats.interactor

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import yokai.domain.stats.StatsSeriesRepository
import yokai.domain.stats.testSession

class GetFinishedSeriesTest {
    private val day = LocalDateTime.of(2026, 11, 20, 12, 0)

    private fun manga(id: Long, url: String, status: Int) = Manga.create(url, url.uppercase(), 1L).apply {
        this.id = id
        this.status = status
    }

    private fun chapter(mangaId: Long, url: String, number: Float, read: Boolean = false) = Chapter.create().apply {
        manga_id = mangaId
        this.url = url
        chapter_number = number
        this.read = read
    }

    /** Answers from [manga] and [chapters], remembering which series' chapters were asked for. */
    private class FakeRepository(val manga: List<Manga>, val chapters: List<Chapter>) : StatsSeriesRepository {
        val chaptersAskedFor = mutableListOf<Long>()

        override suspend fun getChapters(mangaIds: Collection<Long>, filterScanlators: Boolean): Map<Long, List<Chapter>> {
            chaptersAskedFor += mangaIds
            return chapters.filter { it.manga_id in mangaIds }.groupBy { it.manga_id!! }
        }

        override suspend fun getUnreadChapters(mangaIds: Collection<Long>, filterScanlators: Boolean) =
            getChapters(mangaIds, filterScanlators).mapValues { (_, chapters) -> chapters.filter { !it.read } }

        override suspend fun getMangaWithStatus(statuses: Collection<Int>) = manga.filter { it.status in statuses }
    }

    @Test
    fun `finished series need every chapter read, counting ones just finished`() = runBlocking {
        val repository = FakeRepository(
            manga = listOf(
                // Complete, with chapter 2 only finished in a session
                manga(1, "done", SManga.COMPLETED),
                // Complete, but chapter 3 is unread
                manga(2, "behind", SManga.COMPLETED),
                // Every chapter read, but still coming out
                manga(3, "ongoing", SManga.ONGOING),
                // Complete and read, but never read since sessions began
                manga(4, "before stats", SManga.CANCELLED),
            ),
            chapters = listOf(
                chapter(1, "done1", 1f, read = true),
                chapter(1, "done2", 2f),
                chapter(2, "behind1", 1f, read = true),
                chapter(2, "behind3", 3f),
                chapter(3, "ongoing1", 1f, read = true),
                chapter(4, "old1", 1f, read = true),
            ),
        )
        val sessions = listOf(
            testSession(day, 10, series = "done", chapter = "done2", completed = true),
            testSession(day, 10, series = "behind", chapter = "behind1", completed = true),
            testSession(day, 10, series = "ongoing", chapter = "ongoing1", completed = true),
        )

        val finished = GetFinishedSeries(repository).await(sessions)

        assertEquals(listOf("done"), finished.map { it.mangaUrl })
        // Only series that have finished publishing and been read since stats began have their chapters looked up
        assertEquals(listOf(1L, 2L), repository.chaptersAskedFor.sorted())
    }

    @Test
    fun `nothing finished in a session means nothing is looked up`() = runBlocking {
        val repository = FakeRepository(listOf(manga(1, "a", SManga.COMPLETED)), listOf(chapter(1, "a1", 1f, read = true)))

        val finished = GetFinishedSeries(repository).await(listOf(testSession(day, 10, series = "a", chapter = "a1")))

        assertEquals(emptyList<Any>(), finished)
        assertEquals(emptyList<Long>(), repository.chaptersAskedFor)
    }
}
