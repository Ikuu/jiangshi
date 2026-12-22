package eu.kanade.tachiyomi.data.track.kavita

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class KavitaSignInTest {
    private val home = Kavita.Server("Home", "http://home/api", "key")
    private val away = Kavita.Server("Away", "http://away/api", "key")
    private var servers = listOf(home, away)
    private val signIns = mutableListOf<String>()
    private var signIn: (Kavita.Server) -> String = { "${it.name}-${it.apiKey}-${signIns.size}" }
    private val tokens = KavitaTokens({ servers }) { signIns.add(it.name); signIn(it) }

    /** Runs a request against a server that only takes [accepted], and returns the response code. */
    private fun request(accepted: (String?) -> Boolean): Int {
        val server = Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("")
                .code(if (accepted(chain.request().header("Authorization"))) 200 else 401)
                .body("".toResponseBody()).build()
        }
        return OkHttpClient.Builder().addInterceptor(KavitaInterceptor(tokens)).addInterceptor(server).build()
            .newCall(Request.Builder().url("http://home/api/Series/1").build()).execute().use { it.code }
    }

    @Test
    fun `a timeout isn't kept, so the next request signs in`() {
        val working = signIn
        signIn = { throw SocketTimeoutException("timeout") }
        assertThrows(IOException::class.java) { tokens.get(home.apiUrl) }
        signIn = working
        assertEquals("Home-key-2", tokens.get(home.apiUrl))
        assertEquals("Home-key-2", tokens.get(home.apiUrl))
        assertEquals(2, signIns.size)
    }

    @Test
    fun `a server that's down doesn't stop the others`() {
        val working = signIn
        signIn = { if (it == away) throw IOException("refused") else working(it) }
        assertThrows(IOException::class.java) { tokens.get(away.apiUrl) }
        assertEquals("Home-key-2", tokens.get(home.apiUrl))
    }

    @Test
    fun `a new API key signs in again`() {
        tokens.get(home.apiUrl)
        servers = listOf(home.copy(apiKey = "new"))
        assertEquals("Home-new-2", tokens.get(home.apiUrl))
    }

    @Test
    fun `requests waiting on a sign-in that fails share the failure`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        signIn = {
            started.countDown()
            release.await()
            throw IOException("timeout")
        }
        val failures = AtomicInteger()
        val attempt = { try { tokens.get(home.apiUrl) } catch (_: IOException) { failures.incrementAndGet() } }
        val first = thread { attempt() }
        started.await()
        val waiting = List(4) { thread { attempt() } }
        while (waiting.any { it.state != Thread.State.BLOCKED }) Thread.sleep(1)
        release.countDown()
        (waiting + first).forEach { it.join() }
        assertEquals(5, failures.get())
        assertEquals(1, signIns.size)
    }

    @Test
    fun `an expired token is replaced and the request sent again`() {
        assertEquals(200, request { it == "Bearer Home-key-2" })
        assertEquals(200, request { it == "Bearer Home-key-2" })
        assertEquals(2, signIns.size)
    }

    @Test
    fun `a request the server keeps refusing is only retried once`() {
        assertEquals(401, request { false })
        assertEquals(2, signIns.size)
    }
}
