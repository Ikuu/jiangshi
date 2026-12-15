package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.data.backup.restore.restorers.chaptersForRestore
import eu.kanade.tachiyomi.data.backup.restore.restorers.historyForRestore
import eu.kanade.tachiyomi.data.database.models.Chapter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LegacyRestoreTest {
    private fun chapter(series: Long, id: Long?, page: Int) = Chapter.create().apply {
        this.id = id
        manga_id = series
        url = "/1"
        scanlator = "excluded"
        last_page_read = page
        pages_left = 50 - page
    }

    @Test
    fun `relative paths resolve within a series only`() {
        val a = chapter(1, 10, 40)
        val b = chapter(2, 20, 20)
        val history = listOf(BackupHistory("/1", 100, 200))
        assertEquals(20L, historyForRestore(2, listOf(a, b), history).single().chapter_id)
        assertTrue(historyForRestore(2, listOf(a), history).isEmpty())
        assertTrue(historyForRestore(2, listOf(b, chapter(2, 21, 0)), history).isEmpty())
    }

    @Test
    fun `repeated imports keep the hidden chapter ID and both page fields`() {
        var local = chapter(1, 10, 40).apply { bookmark = true }
        repeat(2) {
            local = chaptersForRestore(1, listOf(local), listOf(chapter(1, null, 5))).single()
            assertEquals(10L, local.id)
            assertEquals(40, local.last_page_read)
            assertEquals(10, local.pages_left)
            assertTrue(local.bookmark)
        }
    }

    @Test
    fun `a completed local chapter survives an unfinished backup`() {
        val local = chapter(1, 10, 0).apply { read = true }
        val result = chaptersForRestore(1, listOf(local), listOf(chapter(1, null, 20))).single()
        assertTrue(result.read)
        assertEquals(0, result.last_page_read)
        assertEquals(50, result.pages_left)
    }

    @Test
    fun `duplicate backup rows merge bookmarks and progress`() {
        val first = chapter(1, null, 5).apply { bookmark = true }
        val second = chapter(1, null, 30)
        val result = chaptersForRestore(1, emptyList(), listOf(first, second)).single()
        assertEquals(30, result.last_page_read)
        assertEquals(20, result.pages_left)
        assertTrue(result.bookmark)
    }
}
