package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.track.suwayomi.ServerDownload
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** Following the server's queue for up to 20 minutes is plenty for a few chapters. */
private const val SERVER_DOWNLOAD_CHECKS = 240
private val SERVER_DOWNLOAD_CHECK_INTERVAL = 5.seconds
private const val SERVER_DOWNLOAD_SETTLE_CHECKS = 3
private val SERVER_DOWNLOAD_SETTLE_INTERVAL = 2.seconds

internal suspend fun followServerDownloads(
    fetch: suspend () -> Map<Float, ServerDownload>,
    publish: suspend (Map<Float, ServerDownload>) -> Unit,
) {
    // The server takes a finished chapter off its queue a moment before it counts as downloaded,
    // so chapters that were queued are followed for a few more checks until they show up
    var lastQueued = emptySet<Float>()
    var settleChecks = 0
    repeat(SERVER_DOWNLOAD_CHECKS) {
        val downloads = fetch()
        publish(downloads)
        val queued = downloads.filterValues { it.isQueued }.keys
        val settling = lastQueued.any { number -> downloads[number]?.let { !it.isQueued && !it.isDownloaded && !it.hasError } == true }
        if (queued.isEmpty() && (!settling || settleChecks++ >= SERVER_DOWNLOAD_SETTLE_CHECKS)) return
        if (queued.isNotEmpty()) lastQueued = queued
        delay(if (queued.isEmpty()) SERVER_DOWNLOAD_SETTLE_INTERVAL else SERVER_DOWNLOAD_CHECK_INTERVAL)
    }
}
