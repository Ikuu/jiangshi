package eu.kanade.tachiyomi.data.track.komga

import android.content.Context
import android.graphics.Color
import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.data.track.EnhancedTrackService
import eu.kanade.tachiyomi.data.track.PendingReadMarks
import eu.kanade.tachiyomi.data.track.SyncRecords
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.data.track.updateNewTrackInfo
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.SourceManager
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import okhttp3.Dns
import okhttp3.OkHttpClient
import uy.kohesive.injekt.injectLazy
import yokai.domain.track.interactor.GetTrack
import yokai.i18n.MR
import yokai.util.lang.getString

class Komga(private val context: Context, id: Long) : TrackService(id), EnhancedTrackService {

    companion object {
        const val UNREAD = 1
        const val READING = 2
        const val COMPLETED = 3
    }

    override val client: OkHttpClient =
        networkService.client.newBuilder()
            .dns(Dns.SYSTEM) // don't use DNS over HTTPS as it breaks IP addressing
            .build()

    val api by lazy { KomgaApi(client) }

    private val sourceManager: SourceManager by injectLazy()
    private val records: SyncRecords by injectLazy()
    private val getTrack: GetTrack by injectLazy()

    override fun nameRes() = MR.strings.komga

    override fun getLogo() = R.drawable.ic_tracker_komga

    override fun getTrackerColor() = Color.rgb(0, 94, 211)

    override fun getLogoColor() = Color.argb(0, 51, 37, 50)

    override fun getStatusList() = listOf(UNREAD, READING, COMPLETED)

    override fun isCompletedStatus(index: Int): Boolean = getStatusList()[index] == COMPLETED

    override fun getStatus(status: Int): String = with(context) {
        when (status) {
            UNREAD -> getString(MR.strings.unread)
            READING -> getString(MR.strings.currently_reading)
            COMPLETED -> getString(MR.strings.completed)
            else -> ""
        }
    }

    override fun getGlobalStatus(status: Int): String = with(context) {
        when (status) {
            UNREAD -> getString(MR.strings.plan_to_read)
            READING -> getString(MR.strings.reading)
            COMPLETED -> getString(MR.strings.completed)
            else -> ""
        }
    }

    override fun completedStatus(): Int = COMPLETED
    override fun readingStatus() = READING
    override fun planningStatus() = UNREAD

    override fun getScoreList(): ImmutableList<String> = persistentListOf()

    override fun displayScore(track: Track): String = ""
    override suspend fun add(track: Track): Track {
        track.status = READING
        updateNewTrackInfo(track)
        return api.updateProgress(track)
    }

    override suspend fun update(track: Track, setToRead: Boolean): Track {
        updateTrackStatus(track, setToRead)
        return api.updateProgress(track)
    }

    override suspend fun bind(track: Track): Track {
        return track
    }

    override suspend fun search(query: String): List<TrackSearch> {
        TODO("Not yet implemented: search")
    }

    override val syncsEachChapter = true

    /** Books with a mark still to send stay as they are in the app until it's through. */
    override suspend fun <T : Chapter> confirmRead(track: Track, chapters: List<T>): List<T> {
        val waiting = pending.forManga(track.manga_id).keys
        return chapters.filter { KomgaApi.bookId(it.url) !in waiting }
    }

    private val pending by lazy { PendingReadMarks(records, SyncRecords.KOMGA_READ) }

    /**
     * Sends chapters marked read or unread in the app to the server, for series tracked with it. A change that can't be
     * sent is kept and sent before the series next syncs.
     */
    suspend fun updateChaptersRead(manga: Manga, chapters: List<Chapter>, read: Boolean) {
        if (!isLogged || !accept(sourceManager.getOrStub(manga.source))) return
        val mangaId = manga.id ?: return
        val books = chapters.mapNotNull { KomgaApi.bookId(it.url) }.distinct()
        if (books.isEmpty() || getTrack.awaitAllByMangaId(mangaId).none { it.sync_id == id }) return
        pending.add(mangaId, books, read)
        try {
            sendMarks(mangaId, manga.url, books, read)
        } finally {
            if (pending.forManga(mangaId).isNotEmpty()) DelayedTrackingUpdateJob.setupTask(context)
        }
    }

    /** Books are sent one at a time, so ones that got through before one failed aren't sent again. */
    private suspend fun sendMarks(mangaId: Long, url: String, books: List<String>, read: Boolean) =
        pending.send(mangaId, books, read) { waiting ->
            val sent = mutableListOf<String>()
            try {
                waiting.forEach {
                    api.setBookRead(url, it, read)
                    sent.add(it)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.w(e) { "Could not send read books to Komga for $url, will try again" }
            }
            sent
        }

    /** Read marks still to send, keyed by Komga book ID. */
    suspend fun allPendingMarks(): List<SyncRecords.Mark> = pending.all()

    suspend fun discardPendingMarks(marks: Collection<SyncRecords.Mark>) = pending.discard(marks)

    private suspend fun sendPendingMarks(manga: Manga) {
        val mangaId = manga.id ?: return
        pending.forManga(mangaId).entries.groupBy({ it.value }, { it.key })
            .forEach { (read, books) -> sendMarks(mangaId, manga.url, books, read) }
    }

    /** Tries to send every waiting mark now, rather than on each series' next sync. */
    suspend fun sendAllPendingMarks() {
        pending.all().map { it.mangaId }.distinct().forEach { mangaId ->
            getManga.awaitById(mangaId)?.takeIf { accept(sourceManager.getOrStub(it.source)) }?.let { sendPendingMarks(it) }
        }
    }

    override suspend fun refresh(track: Track): Track {
        // Waiting marks go first, so the server's progress already includes them
        getManga.awaitById(track.manga_id)?.let { sendPendingMarks(it) }
        val remoteTrack = api.getTrackSearch(track.tracking_url)
        track.copyPersonalFrom(remoteTrack)
        track.total_chapters = remoteTrack.total_chapters
        return track
    }

    override suspend fun login(username: String, password: String): Boolean {
        saveCredentials("user", "pass")
        return true
    }

    // TrackService.isLogged works by checking that credentials are saved.
    // By saving dummy, unused credentials, we can activate the tracker simply by login/logout
    override fun loginNoop() {
        saveCredentials("user", "pass")
    }

    override fun getAcceptedSources() = listOf("eu.kanade.tachiyomi.extension.all.komga.Komga")

    override suspend fun match(manga: Manga): TrackSearch? =
        try {
            api.getTrackSearch(manga.url)
        } catch (e: Exception) {
            null
        }
}
