package eu.kanade.tachiyomi.data.track

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import eu.kanade.tachiyomi.core.preference.Preference
import eu.kanade.tachiyomi.core.preference.PreferenceStore
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Properties
import yokai.data.AndroidDatabaseHandler
import yokai.data.Database

/** [SyncRecords] on a real database, with series 1 to 9 in it and [preferences] as saved by an older version. */
class TestSyncRecords(preferences: Map<String, Set<String>> = emptyMap(), series: LongRange = 1L..9L) : AutoCloseable {
    val preferences = preferences.toMutableMap()
    private val file = File.createTempFile("sync_records", ".db")
    val driver = JdbcSqliteDriver(
        "jdbc:sqlite:${file.path}",
        Properties().apply {
            put("foreign_keys", "true")
            put("busy_timeout", "5000")
        },
    )
    private val store = mockk<PreferenceStore> {
        every { getStringSet(any(), any()) } answers {
            val key = firstArg<String>()
            mockk<Preference<Set<String>>> {
                every { get() } answers { this@TestSyncRecords.preferences[key].orEmpty() }
                every { delete() } answers { this@TestSyncRecords.preferences.remove(key) }
            }
        }
    }

    init {
        Database.Schema.create(driver)
        series.forEach(::addSeries)
    }

    val records = newRecords()

    /** The same records as seen after the app restarts. */
    fun newRecords() = SyncRecords(AndroidDatabaseHandler(Database(driver), driver), store)

    fun addSeries(id: Long) {
        driver.execute(
            null,
            "INSERT INTO mangas(_id, source, url, title, status, favorite, initialized, viewer, hide_title, chapter_flags) " +
                "VALUES ($id, 1, '/$id', 'Series $id', 0, 1, 1, 0, 0, 0)",
            0,
        )
    }

    fun deleteSeries(id: Long) {
        driver.execute(null, "DELETE FROM mangas WHERE _id = $id", 0)
    }

    fun count(table: String): Long =
        driver.executeQuery(null, "SELECT count(*) FROM $table", { QueryResult.Value(it.apply { next() }.getLong(0)!!) }, 0).value

    override fun close() {
        driver.close()
        file.delete()
    }
}
