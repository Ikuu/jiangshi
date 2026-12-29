package yokai.presentation.stats

import yokai.domain.stats.Backlog
import yokai.domain.stats.ChallengeCounts
import yokai.domain.stats.ReadingChallenge
import androidx.compose.runtime.Immutable
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.database.models.seriesType
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.util.chapter.ChapterUtil
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.EntryKind
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.system.launchIO
import java.time.Instant
import eu.kanade.tachiyomi.util.chapter.ChapterSort
import yokai.domain.stats.ReadingSuggestion
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.update
import uy.kohesive.injekt.injectLazy
import yokai.domain.manga.interactor.GetLibraryManga
import yokai.domain.manga.interactor.GetManga
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import java.time.temporal.WeekFields
import yokai.domain.stats.GoalProgress
import yokai.domain.stats.ReadingCategory
import yokai.domain.stats.ReadingGoal
import yokai.domain.stats.ReadingPace
import yokai.domain.stats.TripChapter
import yokai.domain.stats.TripSeries
import yokai.domain.stats.UnreadEntry
import eu.kanade.tachiyomi.data.track.kavita.KavitaApi
import yokai.domain.stats.ReadingReview
import yokai.domain.stats.ReviewPeriod
import yokai.domain.stats.Milestones
import yokai.domain.stats.ReadingSession
import yokai.domain.stats.ReadingStats
import yokai.domain.stats.SeriesRecords
import yokai.domain.stats.SeriesStats
import yokai.domain.stats.StatsPeriod
import yokai.domain.stats.Streak
import yokai.domain.stats.interactor.DeleteReadingSession
import yokai.domain.stats.interactor.GetFinishedSeries
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.domain.stats.FinishedSeries
import yokai.domain.stats.StatsSeriesRepository
import eu.kanade.tachiyomi.data.database.models.Chapter
import java.time.LocalDate
import kotlinx.coroutines.Job

class StatsScreenModel : StateScreenModel<StatsScreenModel.State>(State.Loading) {

    private val getReadingSessions: GetReadingSessions by injectLazy()
    private val deleteReadingSession: DeleteReadingSession by injectLazy()
    private val getLibraryManga: GetLibraryManga by injectLazy()
    private val getManga: GetManga by injectLazy()
    private val statsSeries: StatsSeriesRepository by injectLazy()
    private val sourceManager: SourceManager by injectLazy()
    private val trackManager: TrackManager by injectLazy()
    private val preferences: PreferencesHelper by injectLazy()
    private val getFinishedSeries: GetFinishedSeries by injectLazy()
    private val downloadManager: DownloadManager by injectLazy()

    private var sessions: List<ReadingSession> = emptyList()
    private var mangaByKey: Map<SeriesKey, Manga> = emptyMap()
    private var entryKinds: Map<SeriesKey, EntryKinds> = emptyMap()
    private var localKinds: Map<SeriesKey, Map<String, EntryKind>> = emptyMap()

    /** Chapter names by URL, for listing sessions. Sessions only keep the number, which isn't always a real one. */
    private var chapterNames: Map<SeriesKey, Map<String, String>> = emptyMap()

    /** Pages in each entry of Kavita series, by Kavita chapter ID, kept for as long as the screen is open. */
    private var kavitaPages: Map<SeriesKey, Map<Int, Int>> = emptyMap()

    /** Entry types from the Kavita server, kept for as long as the screen is open. */
    private var kavitaKinds: Map<SeriesKey, Map<String, EntryKind>> = emptyMap()
    private var library: List<LibraryManga> = emptyList()

    /** Unread chapters of the library series, by series ID, for the time to clear them. */
    private var unreadChapters: Map<Long, List<Chapter>> = emptyMap()
    private var loadJob: Job? = null

    /** Series read to the end, newest first. */
    private var finishedSeries: List<FinishedSeries> = emptyList()
    private lateinit var seriesRecords: SeriesRecords
    private var backlog: Map<LocalDate, Int> = emptyMap()
    private var librarySummary: LibrarySummary? = null

    private lateinit var challengeCounts: ChallengeCounts

    fun setChallenges(targets: Map<ReadingChallenge, Int>) {
        preferences.readingChallenges().set(ReadingChallenge.encode(targets))
        mutableState.update { if (it is State.Success) it.copy(targets = targets) else it }
    }

    private fun countChallenges(chapters: Map<Long, List<Chapter>>): ChallengeCounts {
        val zone = ZoneId.systemDefault()
        return ChallengeCounts.calculate(sessions, finishedSeries, mangaByKey.values, chapters, LocalDate.now(zone), zone)
    }

    /** Sets the reading goal, or clears it with null. */
    fun setGoal(goal: ReadingGoal?) {
        preferences.readingGoal().set(goal?.encode().orEmpty())
        val current = state.value as? State.Success ?: return
        mutableState.update { build(current.period) }
    }

    fun setPeriod(period: StatsPeriod) {
        val current = state.value as? State.Success ?: return
        if (current.period == period) return
        mutableState.update { build(period) }
    }

    /** The sessions started on [date], earliest first, as the reading calendar counts them. */
    fun sessionsOn(date: LocalDate): List<ReadingSession> {
        val zone = ZoneId.systemDefault()
        return sessions.filter { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() == date }
    }

    /** The name of the chapter a session read, if the series is still in the app. */
    fun chapterName(session: ReadingSession): String? =
        chapterNames[SeriesKey(session.mangaSource, session.mangaUrl)]?.get(session.chapterUrl)?.takeIf { it.isNotBlank() }

    /** Takes a session out of the stats for good, such as one from a reader left open, and works them out again. */
    fun deleteSession(session: ReadingSession) {
        val id = session.id ?: return
        screenModelScope.launchIO {
            try {
                deleteReadingSession.await(id)
            } catch (e: Exception) {
                Logger.e(e) { "Could not delete reading session $id" }
                return@launchIO
            }
            sessions = sessions.filter { it.id != id }
            finishedSeries = getFinishedSeries.await(sessions)
            seriesRecords = SeriesRecords.calculate(sessions, finishedSeries, ZoneId.systemDefault())
            challengeCounts = countChallenges(statsSeries.getChapters(mangaByKey.values.mapNotNull { it.id }, filterScanlators = false))
            librarySummary = librarySummary()
            val period = (state.value as? State.Success)?.period ?: return@launchIO
            mutableState.update { build(period) }
        }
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

    /** Reloads everything, for coming back to the screen after reading. */
    fun refresh() {
        load((state.value as? State.Success)?.period ?: StatsPeriod.WEEK)
    }

    private fun load(period: StatsPeriod) {
        // A visit while the last one is still loading starts again, rather than both writing the results
        loadJob?.cancel()
        loadJob = screenModelScope.launchIO {
            sessions = getReadingSessions.awaitAll()
            finishedSeries = getFinishedSeries.await(sessions)
            seriesRecords = SeriesRecords.calculate(sessions, finishedSeries, ZoneId.systemDefault())
            library = getLibraryManga.await().distinctBy { it.manga.id }
            Backlog.record(preferences.dailyBacklog(), library)
            backlog = Backlog.decode(preferences.dailyBacklog().get())
            unreadChapters = statsSeries.getUnreadChapters(
                library.filter { it.unread > 0 }.mapNotNull { it.manga.id },
                filterScanlators = true,
            )
            val keys = sessions.map { SeriesKey(it.mangaSource, it.mangaUrl) }.toSet()
            mangaByKey = getManga.awaitAll()
                .associateBy { SeriesKey(it.source, it.url) }
                .filterKeys { it in keys }
            val chaptersById = statsSeries.getChapters(mangaByKey.values.mapNotNull { it.id }, filterScanlators = false)
            challengeCounts = countChallenges(chaptersById)
            val chaptersByKey = mangaByKey.mapValues { (_, manga) -> manga.id?.let { chaptersById[it] }.orEmpty() }
            localKinds = chaptersByKey.mapValues { (_, chapters) -> chapters.associate { it.url to ChapterUtil.entryKind(it) } }
            chapterNames = chaptersByKey.mapValues { (_, chapters) -> chapters.associate { it.url to it.name } }
            updateEntryKinds()
            librarySummary = librarySummary()
            mutableState.update { build(period) }
            fetchKavitaLayouts()
        }
    }

    /**
     * Chapter names don't always say whether an entry is a whole volume or an issue, so for Kavita series
     * ask the server, as the series page does. Local guesses show until it answers. The server also says
     * how many pages each entry has, so unread series in the library get a better time to clear them.
     */
    private suspend fun fetchKavitaLayouts() {
        val unreadInLibrary = library.filter { it.unread > 0 }.map { SeriesKey(it.manga.source, it.manga.url) }
        val missing = (mangaByKey.keys + unreadInLibrary).filter { it !in kavitaPages }
        val fetched = fetchKavitaLayouts(missing, trackManager, sourceManager)
        if (fetched.isEmpty()) return

        kavitaPages = kavitaPages + fetched.mapValues { (_, chapters) -> chapters.mapValues { it.value.pages } }
        kavitaKinds = kavitaKinds + fetched.filterKeys { it in localKinds }.mapValues { (key, chapters) ->
            kavitaEntryKinds(localKinds[key].orEmpty().keys, chapters)
        }
        updateEntryKinds()
        librarySummary = librarySummary()
        val period = (state.value as? State.Success)?.period ?: return
        mutableState.update { build(period) }
    }

    private fun updateEntryKinds() {
        entryKinds = localKinds.mapValues { (key, local) -> EntryKinds.from(local, kavitaKinds[key].orEmpty()) }
    }

    private fun build(period: StatsPeriod): State.Success {
        val stats = ReadingStats.calculate(sessions, period, Instant.now(), ZoneId.systemDefault())

        // Series read to the end in the period, most recently finished first
        val periodStart = period.start(Instant.now().atZone(ZoneId.systemDefault()).toLocalDate())
            ?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
        val seriesByKey = stats.series.associateBy { it.key }
        val finished = finishedSeries
            .filter { it.finishedAt >= periodStart }
            .mapNotNull { seriesByKey[SeriesKey(it.mangaSource, it.mangaUrl)] }

        val genres = mutableMapOf<String, Long>()
        stats.series.forEach { series ->
            mangaByKey[series.key]?.genre
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinctBy { it.lowercase(Locale.getDefault()) }
                ?.forEach { genre -> genres[genre] = (genres[genre] ?: 0L) + series.time }
        }

        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        // The streak carries over from yesterday until today is over, so it's at risk until something's read
        val streakAtRisk = stats.currentStreak > 0 && !Streak.counts(stats.readingDays[today] ?: 0L)

        return State.Success(
            period = period,
            stats = stats,
            challenges = challengeCounts,
            targets = ReadingChallenge.decode(preferences.readingChallenges().get()),
            goal = ReadingGoal.decode(preferences.readingGoal().get())
                ?.progress(sessions, now, zone, WeekFields.of(Locale.getDefault()).firstDayOfWeek),
            streakAtRisk = streakAtRisk,
            reviews = listOfNotNull(ReadingReview.months(sessions, zone).firstOrNull(), ReadingReview.years(sessions, zone).firstOrNull()),
            records = seriesRecords,
            milestones = Milestones.calculate(sessions, today, zone, finishedSeries),
            hasAnyReading = sessions.isNotEmpty(),
            mangaByKey = mangaByKey,
            entryKinds = entryKinds,
            finished = finished,
            topGenres = genres.entries.sortedByDescending { it.value }.take(TOP_GENRES).map { it.key to it.value },
            library = librarySummary,
        )
    }

    private fun librarySummary(): LibrarySummary? {
        if (library.isEmpty()) return null

        // Estimate the backlog at each series' pace, going by pages where Kavita or the reader knows them
        val sessionsBySeries = sessions.groupBy { SeriesKey(it.mangaSource, it.mangaUrl) }
        val fallbacks = ReadingPace.Fallbacks(sessions)
        val suggestions = mutableListOf<ReadingSuggestion>()
        val trip = mutableListOf<TripSeries>()
        val estimates = library.filter { it.unread > 0 }.mapNotNull { item ->
            val manga = item.manga
            val key = SeriesKey(manga.source, manga.url)
            val pages = kavitaPages[key]
            val chapters = unreadChapters[manga.id].orEmpty()
            fun entry(chapter: Chapter) = UnreadEntry.of(
                chapter.last_page_read, chapter.pages_left, pages?.get(KavitaApi.chapterId(chapter.url)),
            )
            val category = ReadingCategory.of(manga.seriesType(sourceManager = sourceManager))
            val pace = ReadingPace.forSeries(sessionsBySeries[key].orEmpty(), category, fallbacks)
            val inOrder = chapters.sortedWith(ChapterSort(manga).sortComparator(ignoreAsc = true))
            val next = inOrder.firstOrNull()
            if (next != null) {
                val duration = pace.timeLeft(listOf(entry(next)))
                if (duration != null && duration > 0) suggestions.add(ReadingSuggestion(manga, next, duration, item.lastRead))
            }
            // The same chapter from different scanlators only has to be read once
            val entries = inOrder.distinctBy { if (it.chapter_number >= 0f) it.chapter_number.toString() else it.url }
            val forTrip = entries.asSequence().take(TRIP_CHAPTERS_PER_SERIES)
                .map { chapter -> pace.timeLeft(listOf(entry(chapter)))?.let { TripChapter(chapter, it) } }
                .takeWhile { it != null }.filterNotNull().toList()
            trip.add(TripSeries(manga, if (item.hasRead) item.lastRead else 0L, forTrip))
            pace.timeLeft(entries.map(::entry))
        }

        val today = LocalDate.now()
        val stalledBefore = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(STALLED_DAYS)
        return LibrarySummary(
            seriesCount = library.size,
            unreadChapters = library.sumOf { it.unread },
            backlogTime = estimates.takeIf { it.isNotEmpty() }?.sum(),
            suggestions = suggestions,
            trip = trip,
            history = backlog.filterKeys { it in today.minusDays(29)..today },
            byStatus = library.groupingBy { it.manga.status }.eachCount().entries
                .sortedByDescending { it.value }
                .map { it.key to it.value },
            bySource = library.groupingBy { it.manga.source }.eachCount().entries
                .sortedByDescending { it.value }
                .map { sourceManager.getOrStub(it.key).name to it.value },
            stalled = library
                .filter { it.hasRead && it.unread > 0 && it.lastRead in 1 until stalledBefore }
                .sortedByDescending { it.lastRead }
                .take(STALLED_LIMIT)
                .map { it.manga },
        )
    }

    data class SeriesKey(val source: Long, val url: String)

    @Immutable
    data class LibrarySummary(
        val seriesCount: Int,
        val unreadChapters: Int,
        /** Null until there's enough reading to know a pace, or nothing is unread. */
        val backlogTime: Long?,
        val suggestions: List<ReadingSuggestion>,
        /** Series to pack for a trip from, with their next chapters. */
        val trip: List<TripSeries>,
        val history: Map<LocalDate, Int>,
        val byStatus: List<Pair<Int, Int>>,
        val bySource: List<Pair<String, Int>>,
        val stalled: List<Manga>,
    )

    sealed interface State {
        @Immutable
        data object Loading : State

        @Immutable
        data class Success(
            val period: StatsPeriod,
            val stats: ReadingStats,
            val challenges: ChallengeCounts,
            val targets: Map<ReadingChallenge, Int>,
            /** The reading goal and how far along it is, or null without one. */
            val goal: GoalProgress?,
            /** There's a streak going, and nothing read yet today to keep it. */
            val streakAtRisk: Boolean,
            /** The latest month and year with any reading, for their reviews, or none without reading. */
            val reviews: List<ReviewPeriod>,
            /** All time, whatever the period. */
            val records: SeriesRecords,
            val milestones: Milestones,
            val hasAnyReading: Boolean,
            val mangaByKey: Map<SeriesKey, Manga>,
            val entryKinds: Map<SeriesKey, EntryKinds>,
            /** Series read to the end in the period, most recently finished first. */
            val finished: List<SeriesStats>,
            val topGenres: List<Pair<String, Long>>,
            val library: LibrarySummary?,
        ) : State
    }

    companion object {
        private const val TOP_GENRES = 8
        private const val STALLED_DAYS = 30L
        private const val STALLED_LIMIT = 5

        /** More than enough for the longest trip, at a few minutes a chapter */
        private const val TRIP_CHAPTERS_PER_SERIES = 150
    }
}

val SeriesStats.key: StatsScreenModel.SeriesKey get() = StatsScreenModel.SeriesKey(mangaSource, mangaUrl)
