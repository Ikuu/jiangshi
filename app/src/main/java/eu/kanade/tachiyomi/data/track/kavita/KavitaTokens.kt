package eu.kanade.tachiyomi.data.track.kavita

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * The sign-in token for each Kavita server set up in the extension.
 *
 * Servers sign in separately, so one that's down doesn't affect the others. Failures aren't kept, so the next request
 * tries again, and changing the server's API key signs in again.
 *
 * @param servers the servers set up in the extension at the moment.
 * @param signIn gets a new token from a server, or throws an [IOException].
 */
internal class KavitaTokens(
    private val servers: () -> List<Kavita.Server>,
    private val signIn: (Kavita.Server) -> String,
) {
    private class Entry {
        var apiKey: String? = null
        var token: String? = null
        var failure: IOException? = null
        var failedAt = 0L
    }

    private val entries = ConcurrentHashMap<String, Entry>()

    /**
     * The token for the server at [apiUrl], signing in if there isn't one yet.
     *
     * @param rejected a token the server no longer takes. It's replaced, unless another request already has.
     */
    fun get(apiUrl: String, rejected: String? = null): String {
        val server = servers().find { it.isSetUp && it.apiUrl == apiUrl }
            ?: throw IOException("This Kavita server isn't set up in the extension")
        val askedAt = System.nanoTime()
        val entry = entries.getOrPut(apiUrl) { Entry() }
        synchronized(entry) {
            entry.token?.takeIf { entry.apiKey == server.apiKey && it != rejected }?.let { return it }
            // Requests that waited for a sign-in that failed share its result, rather than each waiting on the server
            entry.failure?.takeIf { entry.apiKey == server.apiKey && entry.failedAt - askedAt > 0 }
                ?.let { throw IOException(it.message, it) }

            entry.apiKey = server.apiKey
            entry.token = null
            entry.failure = null
            try {
                return signIn(server).also { entry.token = it }
            } catch (e: IOException) {
                entry.failure = e
                entry.failedAt = System.nanoTime()
                throw e
            }
        }
    }
}
