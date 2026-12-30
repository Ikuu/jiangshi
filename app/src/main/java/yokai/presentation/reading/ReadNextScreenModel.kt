package yokai.presentation.reading

import androidx.compose.runtime.Immutable
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.system.launchIO
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import uy.kohesive.injekt.injectLazy
import yokai.domain.manga.interactor.GetLibraryManga
import yokai.domain.stats.ReadingSession
import yokai.domain.stats.ReadingSuggestion
import yokai.domain.stats.StatsSeriesRepository
import yokai.domain.stats.TripChapter
import yokai.domain.stats.TripSeries
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.presentation.stats.StatsScreenModel.SeriesKey
import yokai.presentation.stats.UnreadSeries
import yokai.presentation.stats.fetchKavitaLayouts

class ReadNextScreenModel : StateScreenModel<ReadNextScreenModel.State>(State.Loading) {

    private val getReadingSessions: GetReadingSessions by injectLazy()
    private val getLibraryManga: GetLibraryManga by injectLazy()
    private val statsSeries: StatsSeriesRepository by injectLazy()
    private val sourceManager: SourceManager by injectLazy()
    private val trackManager: TrackManager by injectLazy()
    private val downloadManager: DownloadManager by injectLazy()

    /** Pages in each entry of Kavita series, by Kavita chapter ID, kept for as long as the screen is open. */
    private var kavitaPages: Map<SeriesKey, Map<Int, Int>> = emptyMap()
    private var loadJob: Job? = null

    /** Reloads everything, for coming back to the screen after reading. */
    fun refresh() {
        loadJob?.cancel()
        loadJob = screenModelScope.launchIO {
            val sessions = getReadingSessions.awaitAll()
            val unread = getLibraryManga.await().distinctBy { it.manga.id }.filter { it.unread > 0 }
            val chapters = statsSeries.getUnreadChapters(unread.mapNotNull { it.manga.id }, filterScanlators = true)
            mutableState.value = build(unread, chapters, sessions)

            // The server says how many pages each entry has, which gives better times for series not started
            val missing = unread.map { SeriesKey(it.manga.source, it.manga.url) }.filter { it !in kavitaPages }
            val fetched = fetchKavitaLayouts(missing, trackManager, sourceManager)
            if (fetched.isEmpty()) return@launchIO
            kavitaPages = kavitaPages + fetched.mapValues { (_, entries) -> entries.mapValues { it.value.pages } }
            mutableState.value = build(unread, chapters, sessions)
        }
    }

    private fun build(library: List<LibraryManga>, chapters: Map<Long, List<Chapter>>, sessions: List<ReadingSession>): State.Success {
        val unread = UnreadSeries.from(library, chapters, sessions, kavitaPages, sourceManager)
        val stalledBefore = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(STALLED_DAYS)
        return State.Success(
            hasUnread = unread.isNotEmpty(),
            suggestions = unread.mapNotNull { series ->
                val next = series.chapters.firstOrNull() ?: return@mapNotNull null
                val duration = series.timeLeft(listOf(next))?.takeIf { it > 0 } ?: return@mapNotNull null
                ReadingSuggestion(series.item.manga, next, duration, series.item.lastRead)
            },
            trip = unread.map { series ->
                val next = series.chapters.asSequence().take(TRIP_CHAPTERS_PER_SERIES)
                    .map { chapter -> series.timeLeft(listOf(chapter))?.let { TripChapter(chapter, it) } }
                    .takeWhile { it != null }.filterNotNull().toList()
                TripSeries(series.item.manga, if (series.item.hasRead) series.item.lastRead else 0L, next)
            },
            stalled = library
                .filter { it.hasRead && it.lastRead in 1 until stalledBefore }
                .sortedByDescending { it.lastRead }
                .take(STALLED_LIMIT)
                .map { it.manga },
        )
    }

    /** The chapters in [pack] that still have to be downloaded, by series. Ones already in the queue aren't counted. */
    fun toDownload(pack: List<TripSeries>): List<TripSeries> = pack.filter { !it.manga.isLocal() }.mapNotNull { series ->
        val chapters = series.chapters.filter {
            !downloadManager.isChapterDownloaded(it.chapter, series.manga) &&
                downloadManager.getChapterDownloadOrNull(it.chapter) == null
        }
        series.copy(chapters = chapters).takeIf { chapters.isNotEmpty() }
    }

    fun download(pack: List<TripSeries>) {
        toDownload(pack).forEach { series ->
            downloadManager.downloadChapters(series.manga, series.chapters.map { it.chapter })
        }
    }

    sealed interface State {
        @Immutable
        data object Loading : State

        @Immutable
        data class Success(
            val hasUnread: Boolean,
            /** The next chapter of each series, for the ones with a time to go by. */
            val suggestions: List<ReadingSuggestion>,
            /** Series to pack for a trip from, with their next chapters. */
            val trip: List<TripSeries>,
            /** Series started but not opened in a while, most recent first. */
            val stalled: List<Manga>,
        ) : State
    }

    private companion object {
        const val STALLED_DAYS = 30L
        const val STALLED_LIMIT = 5

        /** More than enough for the longest trip, at a few minutes a chapter */
        const val TRIP_CHAPTERS_PER_SERIES = 150
    }
}
