package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupSeries
import eu.kanade.tachiyomi.data.backup.models.BackupSync
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BackupSyncTest {
    private val a = BackupSeries(10L, "/1")
    private val b = BackupSeries(20L, "/1")
    private val original = mapOf(1L to a, 2L to b)
    private val destination = mapOf(a to 2L, b to 1L)
    private val settings = mapOf(
        BackupSync.LINKS to setOf("1:2"),
        BackupSync.READS to setOf("1:12.5:0"),
        BackupSync.BOOKMARKS to setOf("1:11.0:1"),
        BackupSync.KAVITA to setOf("2:512:1"),
        BackupSync.KOMGA to setOf("2:0ABC12DEF:0"),
        BackupSync.TRACKS to setOf("2:8:12.0"),
        "suwayomi_synced_series" to setOf("1"),
    )

    @Test
    fun `protobuf round trip resolves identical paths by source even when IDs are reversed`() {
        val backup = Backup(emptyList(), backupSync = BackupSync.capture(settings, original))
        val encoded = ProtoBuf.encodeToByteArray(Backup.serializer(), backup)
        val decoded = ProtoBuf.decodeFromByteArray(Backup.serializer(), encoded)
        val restored = BackupSync.remap(decoded.backupSync, destination, setOf(1, 2), emptySet())
        assertEquals(
            mapOf(
                BackupSync.LINKS to setOf("2:1"),
                BackupSync.READS to setOf("2:12.5:0"),
                BackupSync.BOOKMARKS to setOf("2:11.0:1"),
                BackupSync.KAVITA to setOf("1:512:1"),
                BackupSync.KOMGA to setOf("1:0ABC12DEF:0"),
                BackupSync.TRACKS to setOf("1:8:12.0"),
            ),
            restored,
        )
    }

    @Test
    fun `missing series and existing links do not adopt stale IDs or replay old mutations`() {
        val records = BackupSync.capture(settings, original)
        assertTrue(BackupSync.remap(records, mapOf(a to 2L), emptySet(), emptySet()).isEmpty())
        assertTrue(BackupSync.remap(records, destination, emptySet(), setOf("2:5")).isEmpty())
        assertTrue(BackupSync.capture(settings, emptyMap()).isEmpty())
    }

    @Test
    fun `invalid records cannot set arbitrary preferences or link a series to itself`() {
        val records = listOf(
            BackupSync(a, "unexpected", value = "12:0"),
            BackupSync(a, BackupSync.READS, value = "NaN:1"),
            BackupSync(a, BackupSync.KAVITA, value = "4:5:0"),
            BackupSync(a, BackupSync.KOMGA, value = "../x:1"),
            BackupSync(a, BackupSync.LINKS, a),
        )
        assertTrue(BackupSync.remap(records, destination, setOf(1, 2), emptySet()).isEmpty())
    }
}
