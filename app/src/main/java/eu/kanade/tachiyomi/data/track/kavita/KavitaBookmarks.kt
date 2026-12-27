package eu.kanade.tachiyomi.data.track.kavita

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.favourites.FavouritePage
import eu.kanade.tachiyomi.data.favourites.FavouritePages
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.sourcePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uy.kohesive.injekt.injectLazy

/** Keeps favourite pages from Kavita the same as the pages bookmarked on the server. */
class KavitaBookmarks(private val trackManager: TrackManager) {
    private val favourites: FavouritePages by injectLazy()
    private val lock = Mutex()

    fun accepts(sourceId: Long): Boolean =
        trackManager.sourceManager.get(sourceId)?.let { trackManager.kavita.accept(it) } == true

    /** Syncs every Kavita source that's set up. Returns whether all of them could be. */
    suspend fun syncAll(): Boolean =
        trackManager.sourceManager.getOnlineSources().filter { accepts(it.id) }.map { sync(it.id) }.all { it }

    /** Sends changes made in the app that are still waiting. Returns how many sources still have some. */
    suspend fun sendWaiting(): Int = favourites.waitingSources().filter(::accepts).count { !sync(it) }

    /**
     * Sends pages added and removed in the app, then brings in what has changed on the server. Returns false if the
     * server couldn't be reached, which leaves everything as it was, to try again later.
     */
    suspend fun sync(sourceId: Long): Boolean = lock.withLock {
        try {
            syncNow(sourceId)
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not sync favourite pages with Kavita" }
            false
        }
    }

    private suspend fun syncNow(sourceId: Long) {
        val preferences = (trackManager.sourceManager.get(sourceId) as? ConfigurableSource)?.sourcePreferences() ?: return
        val address = preferences.getString("APIURL", "").orEmpty().trimEnd('/')
        if (address.isEmpty()) return
        val apiUrl = KavitaApi.getApiFromUrl("$address/")
        val api = trackManager.kavita.api

        // Read before asking the server, so a page added meanwhile isn't taken for one removed there
        val local = favourites.getForSync(sourceId)
        val remote = api.getBookmarks(apiUrl).map { it.toFavourite(sourceId, apiUrl) }
        val plan = plan(local, remote)
        plan.send.forEach {
            api.setBookmark(it.mangaUrl, KavitaApi.chapterId(it.chapterUrl)!!, it.page, true)
        }
        (plan.send + plan.confirm).forEach { favourites.setState(it, FavouritePage.State.ON_SERVER) }
        plan.remove.forEach {
            api.setBookmark(it.mangaUrl, KavitaApi.chapterId(it.chapterUrl)!!, it.page, false)
        }
        (plan.remove + plan.delete).forEach { favourites.delete(it) }
        favourites.addMissing(plan.add)

        val apiKey = preferences.getString("APIKEY", "").orEmpty()
        favourites.getForSync(sourceId)
            .filter { it.state == FavouritePage.State.ON_SERVER && !favourites.image(it).exists() }
            .forEach { page ->
                try {
                    api.getBookmarkImage(apiUrl, apiKey, KavitaApi.chapterId(page.chapterUrl)!!, page.page)
                        .use { response -> favourites.saveImage(page) { response.body.byteStream() } }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Logger.w(e) { "Could not get the image of a favourite page from Kavita" }
                }
            }
    }

    private fun BookmarkDto.toFavourite(sourceId: Long, apiUrl: String) = FavouritePage(
        source = sourceId,
        mangaUrl = "$apiUrl/Series/$seriesId",
        mangaTitle = series?.name.orEmpty(),
        chapterUrl = "/Chapter/$chapterId",
        chapterName = chapterTitle.orEmpty(),
        page = page,
        createdAt = System.currentTimeMillis(),
        state = FavouritePage.State.ON_SERVER,
    )

    /** What to do to make the app and the server the same. */
    internal class Plan(
        /** Added in the app, to send */
        val send: List<FavouritePage>,
        /** Added in the app and on the server already */
        val confirm: List<FavouritePage>,
        /** Removed in the app, to remove from the server */
        val remove: List<FavouritePage>,
        /** Gone from the server, to delete here */
        val delete: List<FavouritePage>,
        /** New on the server, to add here */
        val add: List<FavouritePage>,
    )

    internal companion object {
        private fun FavouritePage.key() = KavitaApi.chapterId(chapterUrl) to page

        fun plan(local: List<FavouritePage>, remote: List<FavouritePage>): Plan {
            val pages = local.filter { KavitaApi.chapterId(it.chapterUrl) != null }
            val onServer = remote.mapTo(mutableSetOf()) { it.key() }
            val here = pages.mapTo(mutableSetOf()) { it.key() }
            val (added, notAdded) = pages.partition { it.state == FavouritePage.State.LOCAL }
            val (removed, synced) = notAdded.partition { it.state == FavouritePage.State.REMOVING }
            return Plan(
                send = added.filter { it.key() !in onServer },
                confirm = added.filter { it.key() in onServer },
                remove = removed.filter { it.key() in onServer },
                delete = (removed + synced).filter { it.key() !in onServer },
                add = remote.filter { it.key() !in here }.distinctBy { it.key() },
            )
        }
    }
}
