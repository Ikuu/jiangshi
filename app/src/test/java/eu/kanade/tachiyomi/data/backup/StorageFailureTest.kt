package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.create.publishBackup
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.download.hasAllPages
import eu.kanade.tachiyomi.data.download.publishArchive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StorageFailureTest {
    @Test
    fun `old backup survives failed rename and failed validation`() {
        for (rename in listOf(false, true)) {
            var pruned = false
            assertThrows(IllegalStateException::class.java) {
                publishBackup<Unit>({ rename }, { error("unreadable file") }, { pruned = true })
            }
            assertFalse(pruned)
        }
    }

    @Test
    fun `backup rotation recognises old and new filenames and ignores temporary files`() {
        val name = Backup.getBackupFilename()
        assertTrue(Backup.filenameRegex.matches(name))
        assertTrue(Backup.filenameRegex.matches("tachiyomi_2026-01-02_03-04.tachibk"))
        assertFalse(Backup.filenameRegex.matches("$name.tmp"))
        val calls = mutableListOf<String>()
        publishBackup({ calls.add("rename") }, { calls.add("validate") }, { calls.add("prune") })
        assertEquals(listOf("rename", "validate", "prune"), calls)
    }

    @Test
    fun `failed archive finalisation preserves pages`() {
        for (rename in listOf(false, true)) {
            var deleted = false
            assertThrows(IllegalStateException::class.java) {
                publishArchive({ rename }, { false }, { deleted = true })
            }
            assertFalse(deleted)
        }
    }

    @Test
    fun `incomplete directories cannot be archived`() {
        val pages = listOf("001__001.jpg", "001__002.jpg", "ComicInfo.xml", ".nomedia", "002.tmp")
        assertFalse(hasAllPages(emptyList(), 0))
        assertFalse(hasAllPages(pages, 2))
        assertTrue(hasAllPages(pages + "002.jpg", 2))
    }
}
