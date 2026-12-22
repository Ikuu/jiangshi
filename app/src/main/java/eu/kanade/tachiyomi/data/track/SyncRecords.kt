package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.core.preference.PreferenceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import yokai.data.Database
import yokai.data.DatabaseHandler

/**
 * What syncing with servers and trackers has to remember: linked series, marks and tracker updates still to send, and
 * which series have synced once. They're deleted along with their series, since its ID can be given to a new one, and
 * nothing is saved for a series that isn't in the database.
 *
 * Versions before 1.15.0 kept these in preferences, which are moved over before anything is read or saved.
 */
class SyncRecords(
    private val handler: DatabaseHandler,
    private val preferenceStore: PreferenceStore,
) {
    data class Mark(val mangaId: Long, val chapter: String, val marked: Boolean)

    data class Tracking(val mangaId: Long, val syncId: Long, val lastChapterRead: Float)

    private val importLock = Mutex()

    @Volatile
    private var imported = false

    private suspend fun <T> records(inTransaction: Boolean = false, block: suspend Database.() -> T): T {
        importPreferences()
        return handler.await(inTransaction, block)
    }

    private suspend fun importPreferences() {
        if (imported) return
        importLock.withLock {
            if (imported) return
            val old = preferenceKeys.associateWith { preferenceStore.getStringSet(it).get() }.filterValues { it.isNotEmpty() }
            if (old.isNotEmpty()) {
                handler.await(inTransaction = true) { insert(old) }
                // Only once they're saved. If this is cut short, saving them again changes nothing
                old.keys.forEach { preferenceStore.getStringSet(it).delete() }
            }
            imported = true
        }
    }

    private fun Database.exists(mangaId: Long) = mangasQueries.findById(mangaId).executeAsOneOrNull() != null

    // Links

    suspend fun linkedTo(mangaId: Long): Long? =
        records { sync_recordsQueries.findLinked(mangaId).executeAsOneOrNull() }

    fun subscribeLinkedTo(mangaId: Long): Flow<Long?> = flow {
        importPreferences()
        emitAll(handler.subscribeToOneOrNull { sync_recordsQueries.findLinked(mangaId) })
    }

    /** Every series in a link. */
    suspend fun linkedIds(): Set<Long> = records {
        sync_recordsQueries.findLinks().executeAsList().flatMapTo(mutableSetOf()) { listOf(it.manga_id, it.other_id) }
    }

    /** Links two series, replacing any links either had. */
    suspend fun link(mangaId: Long, otherId: Long) = records(inTransaction = true) {
        if (mangaId == otherId || !exists(mangaId) || !exists(otherId)) return@records
        sync_recordsQueries.deleteLinks(mangaId)
        sync_recordsQueries.deleteLinks(otherId)
        sync_recordsQueries.insertLink(mangaId, otherId)
    }

    suspend fun unlink(mangaId: Long) {
        records { sync_recordsQueries.deleteLinks(mangaId) }
    }

    // Marks to send

    suspend fun marks(kind: String): List<Mark> = records {
        sync_recordsQueries.findMarks(kind).executeAsList().map { Mark(it.manga_id, it.chapter, it.marked) }
    }

    /** One series' marks by chapter. */
    suspend fun marks(kind: String, mangaId: Long): Map<String, Boolean> = records {
        sync_recordsQueries.findMarksForManga(kind, mangaId).executeAsList().associate { it.chapter to it.marked }
    }

    /** The latest mark for a chapter replaces any earlier one still waiting. */
    suspend fun addMarks(kind: String, mangaId: Long, chapters: Collection<String>, marked: Boolean) =
        records(inTransaction = true) {
            if (exists(mangaId)) chapters.forEach { sync_recordsQueries.upsertMark(kind, mangaId, it, marked) }
        }

    /** Leaves a chapter's mark if it has changed since. */
    suspend fun removeMarks(kind: String, marks: Collection<Mark>) = records(inTransaction = true) {
        marks.forEach { sync_recordsQueries.deleteMark(kind, it.mangaId, it.chapter, it.marked) }
    }

    // Tracker updates to send

    suspend fun trackings(): List<Tracking> = records {
        sync_recordsQueries.findTracks().executeAsList()
            .map { Tracking(it.manga_id, it.sync_id, it.last_chapter_read.toFloat()) }
    }

    /** Keeps the furthest chapter when one's already waiting for the same tracker. */
    suspend fun addTracking(mangaId: Long, syncId: Long, lastChapterRead: Float) =
        records(inTransaction = true) { insertTracking(mangaId, syncId, lastChapterRead) }

    /** Leaves a tracker's update if it has moved on since. */
    suspend fun removeTrackings(trackings: Collection<Tracking>) = records(inTransaction = true) {
        trackings.forEach { sync_recordsQueries.deleteTrack(it.mangaId, it.syncId, it.lastChapterRead.toDouble()) }
    }

    /** How many marks and tracker updates are waiting. */
    suspend fun pendingCount(): Int = records { sync_recordsQueries.countPending().executeAsOne().toInt() }

    fun subscribePendingCount(): Flow<Int> = flow {
        importPreferences()
        emitAll(handler.subscribeToOne { sync_recordsQueries.countPending() }.map { it.toInt() })
    }

    // Series synced once

    suspend fun isSynced(kind: String, mangaId: Long): Boolean =
        records { sync_recordsQueries.isSynced(kind, mangaId).executeAsOne() > 0 }

    suspend fun setSynced(kind: String, mangaId: Long) = records(inTransaction = true) {
        if (exists(mangaId)) sync_recordsQueries.insertSynced(kind, mangaId)
    }

    // Backups, which keep the text the preferences had

    /** Links, marks and tracker updates as text starting with a series' ID, by [preferenceKeys]. */
    suspend fun export(): Map<String, Set<String>> = records(inTransaction = true) {
        val links = sync_recordsQueries.findLinks().executeAsList().map { LINKS to "${it.manga_id}:${it.other_id}" }
        val marks = sync_recordsQueries.findAllMarks().executeAsList()
            .map { it.kind to "${it.manga_id}:${it.chapter}:${if (it.marked) "1" else "0"}" }
        val trackings = sync_recordsQueries.findTracks().executeAsList()
            .map { TRACKINGS to "${it.manga_id}:${it.sync_id}:${it.last_chapter_read.toFloat()}" }
        (links + marks + trackings).groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }

    /** Adds records in the format [export] gives, leaving any there are already as they are. */
    suspend fun import(records: Map<String, Set<String>>) = records(inTransaction = true) { insert(records) }

    private fun Database.insert(records: Map<String, Set<String>>) {
        records.forEach { (key, entries) ->
            for (entry in entries) {
                val parts = entry.split(':')
                val mangaId = parts[0].toLongOrNull()?.takeIf { exists(it) } ?: continue
                when (key) {
                    LINKS -> {
                        val otherId = parts.getOrNull(1)?.toLongOrNull()?.takeIf { it != mangaId && exists(it) } ?: continue
                        val taken = listOf(mangaId, otherId)
                            .any { sync_recordsQueries.findLinked(it).executeAsOneOrNull() != null }
                        if (!taken) sync_recordsQueries.insertLink(mangaId, otherId)
                    }
                    in MARKS -> if (parts.size == 3) {
                        sync_recordsQueries.insertMissingMark(key, mangaId, parts[1], parts[2] == "1")
                    }
                    TRACKINGS -> if (parts.size == 3) {
                        insertTracking(mangaId, parts[1].toLongOrNull() ?: continue, parts[2].toFloatOrNull() ?: continue)
                    }
                    in SYNCED -> sync_recordsQueries.insertSynced(key, mangaId)
                }
            }
        }
    }

    private fun Database.insertTracking(mangaId: Long, syncId: Long, lastChapterRead: Float) {
        if (!exists(mangaId)) return
        val waiting = sync_recordsQueries.findTrack(mangaId, syncId).executeAsOneOrNull()?.toFloat() ?: 0f
        sync_recordsQueries.upsertTrack(mangaId, syncId, maxOf(lastChapterRead, waiting).toDouble())
    }

    // These were the preferences' keys, and backups have them too, so they can't change
    companion object {
        const val LINKS = "linked_series"
        const val TRACKINGS = "pref_tracking_for_online"

        /** By chapter number */
        const val SUWAYOMI_READ = "suwayomi_pending_marks"
        const val SUWAYOMI_BOOKMARKS = "suwayomi_pending_bookmarks"

        /** By the server's chapter ID */
        const val KAVITA_READ = "kavita_pending_marks"
        const val KOMGA_READ = "komga_pending_marks"

        const val SUWAYOMI_READ_SYNCED = "suwayomi_synced_series"
        const val SUWAYOMI_BOOKMARKS_SYNCED = "suwayomi_bookmark_synced_series"

        private val MARKS = setOf(SUWAYOMI_READ, SUWAYOMI_BOOKMARKS, KAVITA_READ, KOMGA_READ)
        private val SYNCED = setOf(SUWAYOMI_READ_SYNCED, SUWAYOMI_BOOKMARKS_SYNCED)

        /** Which series have synced isn't backed up, as a new device has to compare its own library with the server. */
        val preferenceKeys = MARKS + SYNCED + LINKS + TRACKINGS
    }
}
