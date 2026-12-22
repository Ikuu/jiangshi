package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.core.preference.Preference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PendingReadMarksTest {
    private class Entries : Preference<Set<String>> {
        private val state = MutableStateFlow(emptySet<String>())
        override fun key() = "test"
        override fun get() = state.value
        override fun set(value: Set<String>) { state.value = value }
        override fun isSet() = get().isNotEmpty()
        override fun delete() = set(emptySet())
        override fun defaultValue() = emptySet<String>()
        override fun changes() = state
        override fun stateIn(scope: CoroutineScope) = state
    }

    @Test
    fun `an edit in flight cannot be undone by a late retry or an old acknowledgement`() = runBlocking {
        val queue = PendingReadMarks(Entries())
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
    fun `marks for series that are gone are dropped`() = runBlocking {
        val queue = PendingReadMarks(Entries())
        queue.add(1, listOf("12"), true)
        queue.add(2, listOf("12", "13"), false)
        queue.keepSeries { it == 1L }
        assertEquals(listOf(PendingReadMarks.Mark(1, "12", true)), queue.all())
    }
}
