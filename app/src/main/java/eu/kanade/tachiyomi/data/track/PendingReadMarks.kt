package eu.kanade.tachiyomi.data.track

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Marks made in the app that haven't reached a server yet, so they can be sent later, and the server isn't trusted
 * about those chapters until they are. [kind] is which of [SyncRecords]' marks these are.
 */
class PendingReadMarks(private val records: SyncRecords, private val kind: String) {

    private val sendLocks = Array(16) { Mutex() }

    /** A retry must neither overtake a newer edit nor send an old snapshot after that edit succeeded. */
    suspend fun send(
        mangaId: Long,
        chapters: Collection<String>,
        read: Boolean,
        submit: suspend (List<String>) -> Collection<String>,
    ) {
        val sender = sendLocks[Math.floorMod(mangaId.hashCode(), sendLocks.size)]
        sender.withLock {
            val current = forManga(mangaId)
            val waiting = chapters.filter { current[it] == read }
            if (waiting.isEmpty()) return
            val matched = submit(waiting)
            // Only clears marks matching what was sent, so a newer opposite mark made meanwhile stays
            records.removeMarks(kind, matched.map { SyncRecords.Mark(mangaId, it, read) })
        }
    }

    suspend fun all(): List<SyncRecords.Mark> = records.marks(kind)

    /** Chapters of one series with a mark waiting, and whether it marks them read. */
    suspend fun forManga(mangaId: Long): Map<String, Boolean> = records.marks(kind, mangaId)

    suspend fun add(mangaId: Long, chapters: Collection<String>, read: Boolean) =
        records.addMarks(kind, mangaId, chapters, read)

    /** Drops marks that will never go through. */
    suspend fun discard(marks: Collection<SyncRecords.Mark>) = records.removeMarks(kind, marks)
}
