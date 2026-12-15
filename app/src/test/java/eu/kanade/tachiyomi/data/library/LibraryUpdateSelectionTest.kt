package eu.kanade.tachiyomi.data.library

import androidx.work.Data
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.domain.manga.models.Manga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibraryUpdateSelectionTest {
    private fun row(id: Long, category: Int) =
        LibraryManga(Manga.create("/$id", "Series $id", 1L).apply { this.id = id }, category = category)

    @Test
    fun `explicit exclusion wins in either row order even with an include list`() {
        val rows = listOf(row(1, 2), row(1, 3), row(2, 2), row(2, 4))
        for (order in listOf(rows, rows.reversed())) {
            for (include in listOf(emptySet(), setOf(2))) {
                assertEquals(listOf(2L), selectLibraryUpdates(order, include, setOf(3)).map { it.manga.id })
            }
        }
    }

    @Test
    fun `empty and repeated dynamic selections have no shared state`() {
        assertTrue(selectionBatches(emptyList()).isEmpty())
        val first = selectionBatches(listOf(row(1, 2), row(1, 3), row(2, 3)))
        val second = selectionBatches(listOf(row(3, 3)))
        assertEquals(listOf(1L, 2L), first.single().toList())
        assertEquals(listOf(3L), second.single().toList())
    }

    @Test
    fun `large selections survive WorkManager input serialization`() {
        val ids = (1L..1251L).toList()
        val recovered = selectionBatches(ids.map { row(it, 3) }).flatMap { batch ->
            val input = Data.Builder().putLongArray("mangas", batch).putString("target", "CHAPTERS")
                .putInt("category", 3).build()
            Data.fromByteArray(input.toByteArray()).getLongArray("mangas")!!.toList()
        }
        assertEquals(ids, recovered)
    }

    @Test
    fun `failed setup and cancellation release the worker slot`() {
        val slot = ActiveUpdate<String>()
        assertThrows(IllegalStateException::class.java) {
            runBlocking { slot.runIfIdle<Unit>("manual") { error("database offline") } }
        }
        assertThrows(CancellationException::class.java) {
            runBlocking { slot.runIfIdle<Unit>("auto") { throw CancellationException() } }
        }
        runBlocking {
            val result = slot.runIfIdle("next") {
                assertNull(slot.runIfIdle("concurrent") { true })
                assertEquals("next", slot.current)
                true
            }
            assertEquals(true, result)
        }
        assertNull(slot.current)
    }
}
