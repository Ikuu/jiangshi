package eu.kanade.tachiyomi.ui.reader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ChapterHistoryTimerTest {
    @Test
    fun `deferred first write cannot consume time from the next chapter`() {
        val timer = ChapterHistoryTimer()
        timer.start(100)
        val first = timer.stop(5100)
        timer.start(5100)
        assertEquals(5000L, first)
        assertEquals(2000L, timer.stop(7100))
    }

    @Test
    fun `repeated pause and resume events count each interval once`() {
        val timer = ChapterHistoryTimer()
        timer.start(10)
        timer.start(20)
        assertEquals(30L, timer.stop(40))
        assertNull(timer.stop(50))
        timer.start(90)
        assertEquals(10L, timer.stop(100))
    }
}
