package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.domain.manga.models.Manga
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class UnifiedSeriesTest {
    private val kavita = Manga.create("k", "K", 1L).apply { id = 10L }
    private val suwayomi = Manga.create("s", "S", 2L).apply { id = 20L }

    private fun chapter(id: Long, number: Float, label: String = "Chapter $number") = Chapter.create().apply {
        this.id = id
        name = label
        url = "/$id"
        chapter_number = number
    }

    @Test
    fun `fills gaps and hands back to the preferred server without mixing chapter loaders`() {
        val local = listOf(chapter(3, 3f), chapter(1, 1f))
        val remote = listOf(chapter(4, 1f), chapter(5, 2f), chapter(6, 2.5f), chapter(7, 3f))
        val merged = UnifiedSeries.merge(kavita, local, suwayomi, remote)
        assertEquals(listOf(1L, 5L, 6L, 3L), merged.numbered.map { it.preferred.chapter.id })
        assertSame(suwayomi, merged.segment(1, false)!!.next!!.manga)
        assertEquals(listOf(5L, 6L), merged.segment(5, false)!!.chapters.map { it.id })
        assertSame(kavita, merged.segment(6, false)!!.next!!.manga)
        assertEquals(4L, merged.segment(4, false)!!.chapters.first().id)
        assertNull(merged.segment(3, false)!!.next)
    }

    @Test
    fun `read on either side counts once and a started edition keeps its own position`() {
        val first = chapter(1, 1f)
        val other = chapter(2, 1f).apply { read = true }
        val started = chapter(4, 2f).apply { last_page_read = 8 }
        val merged = UnifiedSeries.merge(kavita, listOf(first, chapter(3, 2f)), suwayomi, listOf(other, started))
        assertEquals(true, merged.numbered.first().read)
        assertSame(started, merged.next!!.preferred.chapter)
        assertEquals(false, first.read)
        assertEquals(8, started.last_page_read)
    }

    @Test
    fun `volumes specials and unknown numbers never hide chapters or become handoffs`() {
        val extra = listOf(chapter(1, 1f, "Volume 1"), chapter(2, -1f), chapter(3, 1f).apply { scanlator = "Special" })
        val merged = UnifiedSeries.merge(kavita, extra, suwayomi, listOf(chapter(4, 1f), chapter(5, 1f)))
        assertEquals(3, merged.extras.size)
        assertEquals(2, merged.numbered.single().editions.size)
        assertNull(merged.segment(1, false))
        assertNull(merged.segment(4, false)!!.next)
    }

    @Test
    fun `skipping read chapters keeps the selected edition and bypasses read gaps`() {
        val local = listOf(chapter(1, 1f).apply { read = true }, chapter(3, 3f))
        val merged = UnifiedSeries.merge(kavita, local, suwayomi, listOf(chapter(2, 2f).apply { read = true }))
        assertEquals(local, merged.segment(1, true)!!.chapters)
        assertNull(merged.segment(1, true)!!.next)
    }
}
