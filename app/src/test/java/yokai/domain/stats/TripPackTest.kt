package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.MangaImpl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TripPackTest {
    private fun series(name: String, lastRead: Long, vararg minutes: Long) = TripSeries(
        MangaImpl().apply {
            title = name
            url = name
        },
        lastRead,
        minutes.mapIndexed { index, time ->
            TripChapter(Chapter.create().apply { url = "$name/$index"; chapter_number = index + 1f }, time * 60_000L)
        },
    )

    private fun pack(minutes: Long, vararg series: TripSeries) =
        TripPack.pack(series.toList(), minutes * 60_000L).associate { it.manga.title to it.chapters.map { c -> c.chapter.chapter_number.toInt() } }

    @Test
    fun `takes chapters in turn from the series being read`() {
        val packed = pack(60, series("A", 2, 10, 10, 10, 10, 10), series("B", 1, 10, 10, 10, 10, 10))
        assertEquals(mapOf("A" to listOf(1, 2, 3), "B" to listOf(1, 2, 3)), packed)
    }

    @Test
    fun `never goes over the time and fills an exact fit`() {
        val series = arrayOf(series("A", 3, 25, 25), series("B", 2, 40), series("C", 1, 5, 5))
        assertEquals(mapOf("A" to listOf(1), "C" to listOf(1)), pack(30, *series))
        assertTrue(pack(4, *series).isEmpty())
    }

    @Test
    fun `a series stops at a chapter that doesn't fit, rather than skipping it`() {
        assertEquals(mapOf("A" to listOf(1)), pack(30, series("A", 1, 10, 60, 5)))
    }

    @Test
    fun `older and unstarted series only fill what's left`() {
        val recent = (5L downTo 2L).map { series("Recent $it", it, 10) }.toTypedArray()
        val others = arrayOf(series("New", 0, 10, 10), series("Older", 1, 10))
        assertEquals(recent.map { it.manga.title }.toSet(), pack(40, *others, *recent).keys)
        assertEquals(mapOf("Older" to listOf(1), "New" to listOf(1)), pack(60, *others, *recent).filterKeys { "Recent" !in it })
    }

    @Test
    fun `another series takes the place of one that runs out`() {
        val long = series("Long", 9, *LongArray(20) { 10 })
        val short = (8L downTo 5L).map { series("Short $it", it, 10) }.toTypedArray()
        val packed = pack(100, series("New", 0, 10), long, *short)
        assertEquals(4, packed.keys.count { it.startsWith("Short") })
        assertEquals((1..6).toList(), packed["Long"])
        assertTrue("New" !in packed)
    }
}
