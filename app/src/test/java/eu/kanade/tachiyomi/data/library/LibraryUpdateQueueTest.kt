package eu.kanade.tachiyomi.data.library

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibraryUpdateQueueTest {
    // Sources are the tens digit
    private val queue = LibraryUpdateQueue<Int> { it / 10L }

    @Test
    fun `a source being updated takes added series without a second worker`() {
        assertEquals(listOf(1L, 2L), queue.add(listOf(10, 20)))
        assertEquals(10, queue.next(1))
        assertEquals(emptyList<Long>(), queue.add(listOf(11)))
        assertEquals(11, queue.next(1))
        assertNull(queue.next(1))
        assertEquals(20, queue.next(2))
    }

    @Test
    fun `a finished source needs a new worker, and series aren't updated twice`() {
        queue.add(listOf(10))
        queue.next(1)
        assertNull(queue.next(1))
        assertEquals(listOf(1L), queue.add(listOf(10, 11)))
        assertEquals(11, queue.next(1))
        assertEquals(2, queue.size)
    }

    @Test
    fun `an abandoned source can be started again`() {
        queue.add(listOf(10, 11))
        queue.abandon(1)
        assertNull(queue.next(1))
        assertEquals(listOf(1L), queue.add(listOf(12)))
    }

    @Test
    fun `nothing is lost or repeated when series are added while workers finish`() {
        repeat(200) {
            val queue = LibraryUpdateQueue<Int> { it % 3L }
            val updated = ConcurrentLinkedQueue<Int>()
            val pool = Executors.newFixedThreadPool(8)
            val done = CountDownLatch(300)
            fun work(source: Long) {
                while (true) {
                    updated.add(queue.next(source) ?: return)
                    done.countDown()
                }
            }
            (0 until 300).chunked(5).forEach { batch ->
                pool.execute { queue.add(batch).forEach { source -> pool.execute { work(source) } } }
            }
            assertTrue(done.await(10, TimeUnit.SECONDS))
            pool.shutdown()
            assertEquals((0 until 300).toList(), updated.sorted())
        }
    }
}
