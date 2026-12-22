package eu.kanade.tachiyomi.data.track

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PendingReadMarksTest {
    private val test = TestSyncRecords()
    private val queue = PendingReadMarks(test.records, SyncRecords.KAVITA_READ)

    @AfterEach
    fun tearDown() = test.close()

    @Test
    fun `an edit in flight cannot be undone by a late retry or an old acknowledgement`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        queue.add(1, listOf("12", "13"), true)
        val first = launch {
            queue.send(1, listOf("12", "13"), true) {
                started.complete(Unit)
                release.await()
                listOf("12")
            }
        }
        started.await()
        queue.add(1, listOf("12"), false)
        release.complete(Unit)
        first.join()
        assertEquals(mapOf("12" to false, "13" to true), queue.forManga(1))
        queue.send(1, listOf("12"), false) { it }
        queue.send(1, listOf("12"), true) { error("stale request") }
        assertEquals(mapOf("13" to true), queue.forManga(1))
    }

    @Test
    fun `each server's marks are kept apart`() = runBlocking {
        queue.add(1, listOf("12"), true)
        PendingReadMarks(test.records, SyncRecords.KOMGA_READ).add(1, listOf("12"), false)
        assertEquals(listOf(SyncRecords.Mark(1, "12", true)), queue.all())
        queue.discard(queue.all())
        assertEquals(emptyList<SyncRecords.Mark>(), queue.all())
        assertEquals(1, test.records.pendingCount())
    }
}
