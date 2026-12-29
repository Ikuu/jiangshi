package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.MangaImpl
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReadingChallengeTest {
    private val day = LocalDateTime.of(2026, 1, 2, 12, 0)
    private val old = day.minusYears(1).toInstant(ZoneOffset.UTC).toEpochMilli()
    // The real genre getter consults Android's custom series settings for library entries.
    private val manga = object : MangaImpl(id = 1, source = 1, url = "a") {
        override var genre: String? = "Drama, comedy, COMEDY, "
    }.apply {
        favorite = true
        date_added = old
    }
    private fun chapter(url: String, number: Float) = Chapter.create().apply {
        this.url = url
        name = "Chapter $number"
        chapter_number = number
        date_fetch = old
    }

    private fun counts(rows: List<ReadingSession>, chapters: List<Chapter>, zone: ZoneOffset = ZoneOffset.UTC) =
        ChallengeCounts.calculate(
            rows, FinishedSeries.calculate(rows, setOf(1L to "a")), listOf(manga),
            mapOf(1L to chapters), day.toLocalDate(), zone,
        ).counts

    @Test
    fun `multiple independent targets survive a round trip and bad preferences are ignored`() {
        val targets = mapOf(ReadingChallenge.SERIES to 2, ReadingChallenge.GENRES to 5)
        val saved = ReadingChallenge.encode(targets) + setOf("BACKLOG:0", "BACKLOG:-3", "SERIES:no", "OTHER:2")
        assertEquals(targets, ReadingChallenge.decode(saved))
        assertEquals(emptySet<String>(), ReadingChallenge.encode(emptyMap()))
    }

    @Test
    fun `backlog needs a first finish of an old library chapter and counts scanlators once`() {
        val chapters = listOf(
            chapter("a", 1f), chapter("a2", 1f), chapter("b", 2f), chapter("b2", 2f),
            chapter("new", 3f).apply { date_fetch = day.toInstant(ZoneOffset.UTC).toEpochMilli() },
            chapter("partial", 4f),
        )
        val rows = chapters.map { testSession(day, 5, chapter = it.url, completed = it.url != "partial") } +
            testSession(day.minusYears(1), 5, chapter = "b", completed = true)
        assertEquals(
            mapOf(ReadingChallenge.SERIES to 1, ReadingChallenge.GENRES to 2, ReadingChallenge.BACKLOG to 1),
            counts(rows, chapters),
        )
        manga.favorite = false
        assertEquals(0, counts(rows, chapters)[ReadingChallenge.BACKLOG])
    }

    @Test
    fun `local New Year and session deletion change progress without affecting targets`() {
        val rows = listOf(testSession(day.minusDays(2).withHour(23), 5, completed = true))
        val chapters = listOf(chapter("c1", 1f))
        assertEquals(listOf(0, 0, 0), counts(rows, chapters).values.toList())
        val local = counts(rows, chapters, ZoneOffset.ofHours(1))
        assertEquals(1, local[ReadingChallenge.SERIES])
        assertEquals(1, local[ReadingChallenge.BACKLOG])
        assertEquals(2, local[ReadingChallenge.GENRES])
        assertEquals(listOf(0, 0, 0), counts(emptyList(), chapters).values.toList())
    }
}
