package eu.kanade.tachiyomi.data.coil

import coil3.util.Logger
import java.io.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RedactingLoggerTest {
    @Test
    fun `keys in a cover's URL are hidden and the rest is kept`() {
        assertEquals(
            "Successful - MangaCover(mangaId=1, url=http://home/api/image/series-cover?seriesId=2&apiKey=<hidden>, inLibrary=true)",
            RedactingLogger.redact(
                "Successful - MangaCover(mangaId=1, url=http://home/api/image/series-cover?seriesId=2&apiKey=abc123, inLibrary=true)",
            ),
        )
    }

    @Test
    fun `other kinds of secret are hidden too`() {
        assertEquals("http://a/1?access_token=<hidden>&w=5", RedactingLogger.redact("http://a/1?access_token=abc.def-1&w=5"))
        assertEquals("http://a/1?API_KEY=<hidden>#top", RedactingLogger.redact("http://a/1?API_KEY=abc#top"))
        assertEquals("http://<hidden>@home/cover.jpg", RedactingLogger.redact("http://user:pass@home/cover.jpg"))
    }

    @Test
    fun `addresses without a secret aren't changed`() {
        val url = "https://site.example/covers/12.jpg?width=300&v=2"
        assertEquals(url, RedactingLogger.redact(url))
    }

    @Test
    fun `keys in an error are hidden`() {
        val logged = mutableListOf<String>()
        val logger = object : Logger {
            override var minLevel = Logger.Level.Debug
            override fun log(tag: String, level: Logger.Level, message: String?, throwable: Throwable?) {
                logged.add("$message $throwable")
            }
        }
        RedactingLogger(logger).log("tag", Logger.Level.Error, "Failed", IOException("http://home/cover?apiKey=abc123"))
        assertFalse("abc123" in logged.single())
        assertTrue("apiKey=<hidden>" in logged.single())
    }
}
