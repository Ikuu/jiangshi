package eu.kanade.tachiyomi.data.track

import app.cash.sqldelight.db.QueryResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import yokai.data.Database

class SyncRecordsTest {
    private val old = mapOf(
        SyncRecords.LINKS to setOf("1:2", "3:4"),
        SyncRecords.SUWAYOMI_READ to setOf("1:12.5:0", "1:13.0:1"),
        SyncRecords.SUWAYOMI_BOOKMARKS to setOf("1:11.0:1"),
        SyncRecords.KAVITA_READ to setOf("2:512:1"),
        SyncRecords.TRACKINGS to setOf("2:8:12.0", "3:1:4.5"),
        SyncRecords.SUWAYOMI_READ_SYNCED to setOf("1", "3"),
        SyncRecords.SUWAYOMI_BOOKMARKS_SYNCED to setOf("1"),
    )
    private var test = TestSyncRecords()
    private val records get() = test.records

    private fun start(preferences: Map<String, Set<String>>) {
        test.close()
        test = TestSyncRecords(preferences)
    }

    @AfterEach
    fun tearDown() = test.close()

    @Test
    fun `everything an older version saved is moved over, and only once`() = runBlocking {
        start(old)
        val backedUp = old - setOf(SyncRecords.SUWAYOMI_READ_SYNCED, SyncRecords.SUWAYOMI_BOOKMARKS_SYNCED)
        assertEquals(backedUp, records.export())
        assertEquals(2, records.linkedTo(1))
        assertEquals(1, records.linkedTo(2))
        assertEquals(setOf(1L, 2L, 3L, 4L), records.linkedIds())
        assertTrue(records.isSynced(SyncRecords.SUWAYOMI_READ_SYNCED, 3))
        assertFalse(records.isSynced(SyncRecords.SUWAYOMI_BOOKMARKS_SYNCED, 3))
        assertEquals(6, records.subscribePendingCount().first())
        assertEquals(emptyMap<String, Set<String>>(), test.preferences)

        records.unlink(1)
        assertNull(test.newRecords().linkedTo(1))
    }

    @Test
    fun `being cut short before the old settings are deleted doesn't undo later changes`() = runBlocking {
        start(old)
        records.addMarks(SyncRecords.SUWAYOMI_READ, 1, listOf("12.5"), true)
        test.preferences.putAll(old)
        assertEquals(mapOf("12.5" to true, "13.0" to true), test.newRecords().marks(SyncRecords.SUWAYOMI_READ, 1))
    }

    @Test
    fun `entries for missing series and broken ones are left behind`() = runBlocking {
        start(
            mapOf(
                SyncRecords.LINKS to setOf("1:99", "1:1", "x:2", "1", "1:2", "2:3"),
                SyncRecords.SUWAYOMI_READ to setOf("99:1.0:1", "1:2.0", "1:3.0:1"),
                SyncRecords.TRACKINGS to setOf("99:1:1.0", "1:x:2.0", "1:1:x"),
                SyncRecords.SUWAYOMI_READ_SYNCED to setOf("99", ""),
            ),
        )
        assertEquals(mapOf(SyncRecords.LINKS to setOf("1:2"), SyncRecords.SUWAYOMI_READ to setOf("1:3.0:1")), records.export())
        assertEquals(0, test.count("synced_series"))
    }

    @Test
    fun `deleting a series takes its records with it, so a new one with its ID starts clean`() = runBlocking {
        start(old)
        records.export()
        test.deleteSeries(1)
        test.addSeries(1)
        assertNull(records.linkedTo(1))
        assertNull(records.linkedTo(2))
        assertEquals(emptyMap<String, Boolean>(), records.marks(SyncRecords.SUWAYOMI_READ, 1))
        assertFalse(records.isSynced(SyncRecords.SUWAYOMI_READ_SYNCED, 1))
        assertEquals(mapOf("512" to true), records.marks(SyncRecords.KAVITA_READ, 2))
    }

    @Test
    fun `nothing is saved for a series that isn't there`() = runBlocking {
        records.addMarks(SyncRecords.KAVITA_READ, 99, listOf("1"), true)
        records.addTracking(99, 1, 4f)
        records.setSynced(SyncRecords.SUWAYOMI_READ_SYNCED, 99)
        records.link(1, 99)
        assertEquals(emptyMap<String, Set<String>>(), records.export())
    }

    @Test
    fun `linking replaces the links either series had`() = runBlocking {
        records.link(1, 2)
        records.link(3, 4)
        records.link(4, 1)
        assertEquals(setOf(1L, 4L), records.linkedIds())
        assertNull(records.linkedTo(2))
        assertEquals(4, records.subscribeLinkedTo(1).first())
        records.unlink(4)
        assertNull(records.linkedTo(1))
    }

    @Test
    fun `a tracker's update only moves forward, and one that moved on isn't removed`() = runBlocking {
        records.addTracking(1, 2, 12.1f)
        val sent = records.trackings()
        records.addTracking(1, 2, 3f)
        assertEquals(sent, records.trackings())
        records.addTracking(1, 2, 13f)
        records.removeTrackings(sent)
        assertEquals(listOf(SyncRecords.Tracking(1, 2, 13f)), records.trackings())
        records.removeTrackings(records.trackings())
        assertEquals(0, records.pendingCount())
    }

    @Test
    fun `updating an older database gives the same tables as a new one`() {
        val tables = listOf("linked_series", "pending_marks", "pending_tracks", "synced_series", "favourite_pages")
        fun columns() = tables.map { table ->
            test.driver.executeQuery(null, "SELECT group_concat(name || type || \"notnull\" || pk) FROM pragma_table_info('$table')", {
                QueryResult.Value(it.apply { next() }.getString(0))
            }, 0).value
        }
        val new = columns()
        assertTrue(new.none { it.isNullOrEmpty() })
        tables.forEach { test.driver.execute(null, "DROP TABLE $it", 0) }
        Database.Schema.migrate(test.driver, 32, Database.Schema.version)
        assertEquals(new, columns())
    }
}
