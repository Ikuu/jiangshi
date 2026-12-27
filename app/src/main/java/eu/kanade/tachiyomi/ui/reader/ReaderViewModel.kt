package eu.kanade.tachiyomi.ui.reader

import android.app.Application
import androidx.annotation.ColorInt
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.track.SetChaptersRead
import yokai.domain.stats.Pace
import yokai.domain.stats.ReadingCategory
import yokai.domain.stats.ReadingPace
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.defaultReaderType
import eu.kanade.tachiyomi.data.database.models.orientationType
import eu.kanade.tachiyomi.data.database.models.readingModeType
import eu.kanade.tachiyomi.data.database.models.resolveReadingMode
import eu.kanade.tachiyomi.data.database.models.seriesType
import eu.kanade.tachiyomi.data.database.models.updateCoverLastModified
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.stats.StreakReminder
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.manga.chapter.ChapterItem
import eu.kanade.tachiyomi.ui.reader.chapter.ReaderChapterItem
import eu.kanade.tachiyomi.ui.reader.loader.ChapterLoader
import eu.kanade.tachiyomi.ui.reader.loader.DownloadPageLoader
import eu.kanade.tachiyomi.ui.reader.loader.HttpPageLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.settings.OrientationType
import eu.kanade.tachiyomi.ui.reader.settings.ReadingModeType
import eu.kanade.tachiyomi.util.chapter.ChapterFilter
import eu.kanade.tachiyomi.util.chapter.ChapterSort
import eu.kanade.tachiyomi.util.chapter.updateTrackChapterRead
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.launchNonCancellableIO
import eu.kanade.tachiyomi.util.system.localeContext
import eu.kanade.tachiyomi.util.system.withIOContext
import eu.kanade.tachiyomi.util.system.withUIContext
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import yokai.domain.category.interactor.GetCategories
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.chapter.interactor.UpdateChapter
import yokai.domain.chapter.models.ChapterUpdate
import yokai.domain.download.DownloadPreferences
import yokai.domain.history.interactor.UpsertHistory
import yokai.domain.library.LibraryPreferences
import yokai.domain.manga.interactor.GetManga
import yokai.domain.manga.interactor.UpdateManga
import yokai.domain.manga.models.MangaUpdate
import yokai.domain.stats.ReadingSession
import yokai.domain.stats.ReadingSessionTimer
import yokai.domain.stats.interactor.InsertReadingSession
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.domain.stats.ChapterEndStatus
import eu.kanade.tachiyomi.data.track.LinkedSeries
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import eu.kanade.tachiyomi.data.favourites.isSameChapter
import eu.kanade.tachiyomi.data.favourites.FavouritePages
import eu.kanade.tachiyomi.data.favourites.FavouritePage
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.data.track.UnifiedSeries
import eu.kanade.tachiyomi.data.track.kavita.KavitaReadingLists
import yokai.domain.stats.interactor.GetFinishedSeries
import yokai.domain.stats.ReadingGoal
import yokai.domain.stats.Streak
import eu.kanade.tachiyomi.data.stats.MilestoneNotifier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import yokai.domain.storage.StorageManager
import yokai.domain.track.interactor.GetTrack
import yokai.i18n.MR

/**
 * Presenter used by the activity to perform background operations.
 */
class ReaderViewModel(
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val downloadManager: DownloadManager = Injekt.get(),
    private val coverCache: CoverCache = Injekt.get(),
    private val preferences: PreferencesHelper = Injekt.get(),
    private val chapterFilter: ChapterFilter = Injekt.get(),
    private val storageManager: StorageManager = Injekt.get(),
    private val downloadPreferences: DownloadPreferences = Injekt.get(),
    private val libraryPreferences: LibraryPreferences = Injekt.get(),
) : ViewModel() {
    private val getCategories: GetCategories by injectLazy()
    private val getChapter: GetChapter by injectLazy()
    private val updateChapter: UpdateChapter by injectLazy()
    private val setChaptersRead: SetChaptersRead by injectLazy()
    private val getManga: GetManga by injectLazy()
    private val updateManga: UpdateManga by injectLazy()
    private val upsertHistory: UpsertHistory by injectLazy()
    private val insertReadingSession: InsertReadingSession by injectLazy()
    private val getReadingSessions: GetReadingSessions by injectLazy()
    private val getTrack: GetTrack by injectLazy()

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    private val downloadProvider = DownloadProvider(preferences.context)

    private val eventChannel = Channel<Event>()
    val eventFlow = eventChannel.receiveAsFlow()

    /**
     * The manga loaded in the reader. It can be null when instantiated for a short time.
     */
    val manga: Manga?
        get() = state.value.manga

    val source: Source?
        get() = manga?.source?.let { sourceManager.getOrStub(it) }

    /**
     * The chapter id of the currently loaded chapter. Used to restore from process kill.
     */
    private var chapterId = savedState.get<Long>("chapter_id") ?: -1L
        set(value) {
            savedState["chapter_id"] = value
            field = value
        }

    /**
     * The chapter loader for the loaded manga. It'll be null until [manga] is set.
     */
    private var loader: ChapterLoader? = null

    /**
     * The time the chapter was started reading
     */
    private val historyTimer = ChapterHistoryTimer()

    /** Times reading for the stats screen. Separate from [historyTimer], which feeds history. */
    private val readingSessionTimer = ReadingSessionTimer()
    private val mutablePace = MutableStateFlow<Pace?>(null)
    val pace = mutablePace.asStateFlow()
    private var readingSessionTarget: ReadingSessionTimer.Target? = null

    /** What the page between chapters shows about the reading goal, or null to show nothing. */
    private val mutableChapterEnd = MutableStateFlow<ChapterEndStatus?>(null)
    val chapterEnd = mutableChapterEnd.asStateFlow()
    private var chapterEndJob: Job? = null
    private val openedAt = System.currentTimeMillis()

    /** The chapter to carry on with in a linked series or the sequel, offered after the last chapter here. */
    private val mutableLinkedNext = MutableStateFlow<LinkedSeries.Next?>(null)
    val linkedNext = mutableLinkedNext.asStateFlow()
    private var linkedNextJob: Job? = null

    /** Milestones shown between chapters, with the chapter they were reached in, so each shows after that one only. */
    private val milestoneChapters = ConcurrentHashMap<String, String>()

    /**
     * Relay used when loading prev/next chapter needed to lock the UI (with a dialog).
     */
    private var finished = false
    private var chapterToDownload: Download? = null

    /**
     * Watches the first chapter's pages to switch a series to long strip, until the user picks a
     * reading mode themselves.
     */
    private var longStripDetectionJob: Job? = null

    private val unfilteredChapterList by lazy {
        val manga = manga!!
        runBlocking { getChapter.awaitAll(manga, filterScanlators = false) }
    }

    private var segment: UnifiedSeries.Segment? = null

    /** The Kavita reading list being read, if any, and the chapters on it to show here, in its order */
    private var readingList: KavitaReadingLists.Session? = null
    private var readingListChapters: List<Chapter>? = null
    private lateinit var chapterList: List<ReaderChapter>

    private val favouritePages: FavouritePages by injectLazy()

    /** This series' favourite pages */
    @Volatile
    private var favourites: List<FavouritePage> = emptyList()

    /** The chapter opened at a favourite page, where only reading further than before counts as progress */
    private var lookingBackIn: Long? = null

    private var chapterItems = emptyList<ReaderChapterItem>()

    private val serverSync = ReaderServerSync()
    private val finishWatcher = ChapterFinishWatcher(viewModelScope)

    private val pageSaver = ReaderPageSaver(preferences, downloadPreferences)

    init {
        var secondRun = false
        // To save state
        state.map { it.viewerChapters?.currChapter }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { currentChapter ->
                chapterId = currentChapter.chapter.id!!
                val openAt = currentChapter.openAt
                if (openAt != null) {
                    currentChapter.requestedPage = openAt
                    currentChapter.openAt = null
                } else if (secondRun || !currentChapter.chapter.read) {
                    currentChapter.requestedPage = currentChapter.chapter.last_page_read
                }
                secondRun = true
            }
            .launchIn(viewModelScope)
    }

    /**
     * Called when the user pressed the back button and is going to leave the reader. Used to
     * trigger deletion of the downloaded chapters.
     */
    fun onBackPressed() {
        if (finished) return
        finished = true
        deletePendingChapters()
        val currentChapters = state.value.viewerChapters
        if (currentChapters != null) {
            currentChapters.unref()
            chapterToDownload?.let {
                downloadManager.addDownloadsToStartOfQueue(listOf(it))
            }
        }
    }

    /**
     * Whether this presenter is initialized yet.
     */
    fun needsInit(): Boolean {
        return manga == null || !this::chapterList.isInitialized
    }

    /**
     * Initializes this presenter with the given [mangaId] and [initialChapterId]. This method will
     * fetch the manga from the database and initialize the initial chapter.
     */
    suspend fun init(
        mangaId: Long,
        initialChapterId: Long,
        unified: Boolean = false,
        readingList: KavitaReadingLists.Session? = null,
        openAt: Int? = null,
    ): Result<Boolean> {
        if (!needsInit()) return Result.success(true)
        return withIOContext {
            try {
                val manga = getManga.awaitById(mangaId)
                if (manga != null) {
                    // Decided before the reader saves a mode for a series that has none yet
                    val detectLongStrip = manga.viewer_flags == -1 && manga.defaultReaderType() == 0 &&
                        !ReadingModeType.isWebtoonType(preferences.defaultReadingMode(manga.source))
                    mutableState.update { it.copy(manga = manga) }
                    if (chapterId == -1L) {
                        chapterId = initialChapterId
                    }

                    if (!preferences.incognitoMode().get()) loadPace(manga)

                    NotificationReceiver.dismissNotification(
                        preferences.context,
                        manga.id!!.hashCode(),
                        Notifications.ID_NEW_CHAPTERS,
                    )

                    val source = sourceManager.getOrStub(manga.source)
                    val context = Injekt.get<Application>()
                    loader = ChapterLoader(
                        context, downloadManager, downloadProvider, manga, source,
                        onPagesReplaced = { viewModelScope.launch { eventChannel.send(Event.ReloadViewerChapters) } },
                    )

                    if (unified) {
                        segment = Injekt.get<TrackManager>().linkedSeries.unified(mangaId).first()
                            .segment(chapterId, preferences.skipRead().get())
                    }
                    this@ReaderViewModel.readingList = readingList
                    if (readingList != null) {
                        val chapters = getChapter.awaitAll(mangaId, false)
                        readingListChapters = chapters.find { it.id == chapterId }?.let {
                            Injekt.get<TrackManager>().kavitaReadingLists.chaptersAround(manga, it, chapters, readingList)
                        }
                    }
                    chapterList = getChapterList()
                    favouritePages.subscribe(manga.source, manga.url).onEach { favourites = it }.launchIn(viewModelScope)
                    val initialChapter = chapterList!!.first { chapterId == it.chapter.id }
                    if (openAt != null) {
                        initialChapter.openAt = openAt
                        lookingBackIn = chapterId
                    }
                    val viewerChapters = loadChapter(loader!!, initialChapter)
                    if (detectLongStrip) detectLongStrip(viewerChapters.currChapter)
                    Result.success(true)
                } else {
                    // Unlikely but okay
                    Result.success(false)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                Result.failure(e)
            }
        }
    }

    /** Once per reader, off the chapter-loading path. Avoid scanning the library for a known page pace. */
    private fun loadPace(manga: Manga) = viewModelScope.launchIO {
        try {
            val sessions = getReadingSessions.awaitByManga(manga.source, manga.url)
            val perPage = ReadingPace.perPage(sessions)
            mutablePace.value = if (perPage != null) {
                Pace(perPage, null)
            } else {
                val category = ReadingCategory.of(manga.seriesType(sourceManager = sourceManager))
                ReadingPace.forSeries(sessions, category, getReadingSessions.awaitAll())
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not estimate reading time" }
        }
    }

    private suspend fun getChapterList(): List<ReaderChapter> {
        val manga = manga!!
        val dbChapters = segment?.chapters ?: readingListChapters ?: getChapter.awaitAll(manga.id!!, true)

        val selectedChapter = dbChapters.find { it.id == chapterId }
            ?: error("Requested chapter of id $chapterId not found in chapter list")

        if (readingListChapters != null) return dbChapters.map(::ReaderChapter)

        val chaptersForReader =
            chapterFilter.filterChaptersForReader(dbChapters, manga, selectedChapter)
        if (segment != null) return chaptersForReader.sortedBy { it.chapter_number }.map(::ReaderChapter)
        val chapterSort = ChapterSort(manga, chapterFilter, preferences)
        return chaptersForReader.sortedWith(chapterSort.sortComparator(true)).map(::ReaderChapter)
    }

    suspend fun getChapters(): List<ReaderChapterItem> {
        val manga = manga ?: return emptyList()
        chapterItems = withContext(Dispatchers.IO) {
            val chapterSort = ChapterSort(manga, chapterFilter, preferences)
            val allowed = (segment?.chapters ?: readingListChapters)?.map { it.id }?.toSet()
            val chapters = getChapter.awaitAll(manga, true)
            val dbChapters = if (allowed == null) chapters else chapters.filter { it.id in allowed }
            chapterSort.getChaptersSorted(
                dbChapters,
                filterForReader = true,
                currentChapter = getCurrentChapter()?.chapter,
            ).map {
                ReaderChapterItem(
                    it,
                    manga,
                    it.id == (getCurrentChapter()?.chapter?.id ?: chapterId),
                )
            }
        }

        return chapterItems
    }

    /**
     * Called when the user changed to the given [chapter] when changing pages from the viewer.
     * It's used only to set this chapter as active.
     */
    private fun loadNewChapter(chapter: ReaderChapter) {
        val loader = loader ?: return

        viewModelScope.launchIO {
            Logger.d { "Loading ${chapter.chapter.url}" }

            flushReadTimer()
            restartReadTimer()

            try {
                loadChapter(loader, chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                Logger.e(e) { "Unable to load new chapter" }
            }
        }
    }

    /**
     * Loads the given [chapter] with this [loader] and updates the currently active chapters.
     * Callers must handle errors.
     */
    private suspend fun loadChapter(
        loader: ChapterLoader,
        chapter: ReaderChapter,
    ): ViewerChapters {
        loader.loadChapter(chapter)

        val chapterPos = chapterList.indexOf(chapter) ?: -1
        val newChapters = ViewerChapters(
            chapter,
            chapterList.getOrNull(chapterPos - 1),
            chapterList.getOrNull(chapterPos + 1),
        )

        withUIContext {
            mutableState.update {
                // Add new references first to avoid unnecessary recycling
                newChapters.ref()
                it.viewerChapters?.unref()

                chapterToDownload = deleteChapterFromDownloadQueue(newChapters.currChapter)
                it.copy(viewerChapters = newChapters)
            }
        }
        updateLinkedNext(newChapters)
        return newChapters
    }

    /**
     * Looks for a chapter to carry on with when the chapter being read is the last one here: in the linked
     * series, or failing that in the sequel Kavita has for this series. On a reading list it's the next one there.
     */
    private fun updateLinkedNext(chapters: ViewerChapters) {
        val manga = manga
        linkedNextJob?.cancel()
        if (manga == null || chapters.nextChapter != null) {
            mutableLinkedNext.value = null
            return
        }
        segment?.next?.let {
            mutableLinkedNext.value = LinkedSeries.Next(it.manga, it.chapter, it.server)
            return
        }
        linkedNextJob = viewModelScope.launchIO {
            val trackManager = Injekt.get<TrackManager>()
            readingList?.let {
                mutableLinkedNext.value = trackManager.kavitaReadingLists.nextChapter(manga, chapters.currChapter.chapter, it)
                return@launchIO
            }
            mutableLinkedNext.value = trackManager.linkedSeries.nextChapter(manga, chapters.currChapter.chapter)
                ?: trackManager.kavitaRelated.sequelChapter(manga)
        }
    }

    /**
     * Called when the user is going to load the prev/next chapter through the menu button.
     */
    suspend fun loadChapter(chapter: ReaderChapter): Int? {
        val loader = loader ?: return -1

        Logger.d { "Loading adjacent ${chapter.chapter.url}" }
        var lastPage: Int? = if (chapter.chapter.pages_left <= 1) 0 else chapter.chapter.last_page_read
        mutableState.update { it.copy(isLoadingAdjacentChapter = true) }
        try {
            withIOContext {
                loadChapter(loader, chapter)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            Logger.e(e) { "Unable to load adjacent chapter" }
            lastPage = null
        } finally {
            mutableState.update { it.copy(isLoadingAdjacentChapter = false) }
        }
        return lastPage
    }

    fun toggleRead(chapter: Chapter) {
        val read = !chapter.read
        chapter.read = read
        if (!read) serverSync.onMarkedUnread(chapter)
        viewModelScope.launchNonCancellableIO {
            setChaptersRead.saveInApp(listOf(chapter), read)
            val manga = manga ?: return@launchNonCancellableIO
            setChaptersRead.sendToServers(manga, listOf(chapter), read)
            if (read) setChaptersRead.updateTrackers(manga.id, listOf(chapter))
        }
    }

    fun toggleBookmark(chapter: Chapter) {
        chapter.bookmark = !chapter.bookmark
        viewModelScope.launchNonCancellableIO {
            updateChapter.await(
                ChapterUpdate(
                    id = chapter.id!!,
                    read = chapter.read,
                    bookmark = chapter.bookmark,
                    lastPageRead = chapter.last_page_read.toLong(),
                    pagesLeft = chapter.pages_left.toLong(),
                )
            )
            val manga = manga ?: return@launchNonCancellableIO
            Injekt.get<TrackManager>().updateServerChaptersBookmarked(manga, listOf(chapter), chapter.bookmark)
        }
    }

    /**
     * Called when the viewers decide it's a good time to preload a [chapter] and improve the UX so
     * that the user doesn't have to wait too long to continue reading.
     */
    private suspend fun preload(chapter: ReaderChapter) {
        if (chapter.pageLoader is HttpPageLoader) {
            val manga = manga ?: return
            val isDownloaded = downloadManager.isChapterDownloaded(chapter.chapter, manga)
            if (isDownloaded) {
                chapter.state = ReaderChapter.State.Wait
            }
        }

        if (chapter.state != ReaderChapter.State.Wait && chapter.state !is ReaderChapter.State.Error) {
            return
        }

        Logger.d { "Preloading ${chapter.chapter.url}" }

        val loader = loader ?: return
        withIOContext {
            try {
                loader.loadChapter(chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                return@withIOContext
            }
            eventChannel.trySend(Event.ReloadViewerChapters)
        }
    }

    fun adjacentChapter(next: Boolean): ReaderChapter? {
        val chapters = state.value.viewerChapters
        return if (next) chapters?.nextChapter else chapters?.prevChapter
    }

    /**
     * Called every time a page changes on the reader. Used to mark the flag of chapters being
     * read, update tracking services, enqueue downloaded chapter deletion, and updating the active chapter if this
     * [page]'s chapter is different from the currently active.
     */
    fun onPageSelected(page: ReaderPage, hasExtraPage: Boolean) {
        val currentChapters = state.value.viewerChapters ?: return

        val selectedChapter = page.chapter

        // Keep track of the page on screen so the viewer can restore it after a config change
        // (e.g. rotation). Set synchronously and regardless of incognito/tracking.
        selectedChapter.requestedPage = page.index

        readingSessionTarget(selectedChapter)?.let { target ->
            saveReadingSession(readingSessionTimer.onActivity(target, page.index, System.currentTimeMillis()))
        }

        // Save last page read and mark as read if needed
        val finished = finishWatcher.onPageSelected(page, hasExtraPage) {
            withIOContext { saveChapterProgress(selectedChapter, page, finished = true) }
        }
        viewModelScope.launchNonCancellableIO {
            saveChapterProgress(selectedChapter, page, finished)
        }

        if (selectedChapter != currentChapters.currChapter) {
            Logger.d { "Setting ${selectedChapter.chapter.url} as active" }
            loadNewChapter(selectedChapter)
        }

        val pages = page.chapter.pages ?: return
        val inDownloadRange = page.number.toDouble() / pages.size > 0.2
        if (inDownloadRange) {
            downloadNextChapters()
        }
    }

    private fun downloadNextChapters() {
        val manga = manga ?: return
        viewModelScope.launchNonCancellableIO {
            if (getCurrentChapter()?.pageLoader !is DownloadPageLoader) return@launchNonCancellableIO
            val nextChapter = state.value.viewerChapters?.nextChapter?.chapter ?: return@launchNonCancellableIO
            val chaptersNumberToDownload = preferences.autoDownloadWhileReading().get()
            if (chaptersNumberToDownload == 0 || !manga.favorite) return@launchNonCancellableIO
            val isNextChapterDownloaded = downloadManager.isChapterDownloaded(nextChapter, manga)
            if (isNextChapterDownloaded) {
                downloadAutoNextChapters(chaptersNumberToDownload, nextChapter.id)
            }
        }
    }

    private suspend fun downloadAutoNextChapters(choice: Int, nextChapterId: Long?) {
        val chaptersToDownload = getNextUnreadChaptersSorted(nextChapterId).take(choice - 1)
        if (chaptersToDownload.isNotEmpty()) {
            downloadChapters(chaptersToDownload)
        }
    }

    private suspend fun getNextUnreadChaptersSorted(nextChapterId: Long?): List<ChapterItem> {
        val chapterSort = ChapterSort(manga!!, chapterFilter, preferences)
        return chapterList.map { ChapterItem(it.chapter, manga!!) }
            .filter { !it.read || it.id == nextChapterId }
            .sortedWith(chapterSort.sortComparator(true))
            .takeLastWhile { it.id != nextChapterId }
    }

    /**
     * Downloads the given list of chapters with the manager.
     * @param chapters the list of chapters to download.
     */
    private fun downloadChapters(chapters: List<ChapterItem>) {
        downloadManager.downloadChapters(manga!!, chapters.filter { !it.isDownloaded })
    }

    /**
     * Removes [currentChapter] from download queue
     * if setting is enabled and [currentChapter] is queued for download
     */
    private fun deleteChapterFromDownloadQueue(currentChapter: ReaderChapter): Download? {
        return downloadManager.getChapterDownloadOrNull(currentChapter.chapter)?.apply {
            downloadManager.deletePendingDownloads(this)
        }
    }

    /**
     * Determines if deleting option is enabled and nth to last chapter actually exists.
     * If both conditions are satisfied enqueues chapter for delete
     * @param currentChapter current chapter, which is going to be marked as read.
     */
    private fun deleteChapterIfNeeded(currentChapter: ReaderChapter) {
        viewModelScope.launchNonCancellableIO {
            // Determine which chapter should be deleted and enqueue
            val currentChapterPosition = chapterList.indexOf(currentChapter)
            val removeAfterReadSlots = preferences.removeAfterReadSlots().get()
            val chapterToDelete = chapterList.getOrNull(currentChapterPosition - removeAfterReadSlots)

            if (removeAfterReadSlots != 0 && chapterToDownload != null) {
                downloadManager.addDownloadsToStartOfQueue(listOf(chapterToDownload!!))
            } else {
                chapterToDownload = null
            }
            // Check if deleting option is enabled and chapter exists
            if (removeAfterReadSlots != -1 && chapterToDelete != null) {
                val excludedCategories = preferences.removeExcludeCategories().get().map(String::toInt)
                if (excludedCategories.any()) {
                    val categories = getCategories.awaitByMangaId(manga!!.id!!)
                        .mapNotNull { it.id }
                        .ifEmpty { listOf(0) }

                    if (categories.any { it in excludedCategories }) return@launchNonCancellableIO
                }

                enqueueDeleteReadChapters(chapterToDelete)
            }
        }
    }

    /**
     * Saves this [readerChapter]'s progress (last read page and whether it's [finished]).
     * Nothing is saved in incognito mode, as it would reach trackers and servers the next time they sync.
     */
    private suspend fun saveChapterProgress(readerChapter: ReaderChapter, page: ReaderPage, finished: Boolean) {
        getChapter.awaitById(readerChapter.chapter.id!!)?.let { dbChapter ->
            readerChapter.chapter.bookmark = dbChapter.bookmark
        }

        val chapter = readerChapter.chapter
        if (chapter.id == lookingBackIn && !finished && (chapter.read || page.index <= chapter.last_page_read)) return

        if (!preferences.incognitoMode().get() && page.status !is Page.State.Error) {
            readerChapter.chapter.last_page_read = page.index
            readerChapter.chapter.pages_left = (readerChapter.pages?.size ?: page.index) - page.index
            if (finished) {
                onChapterReadComplete(readerChapter)
            }

            updateChapter.await(
                ChapterUpdate(
                    id = readerChapter.chapter.id!!,
                    read = readerChapter.chapter.read,
                    bookmark = readerChapter.chapter.bookmark,
                    lastPageRead = readerChapter.chapter.last_page_read.toLong(),
                    pagesLeft = readerChapter.chapter.pages_left.toLong(),
                )
            )
            manga?.let { serverSync.onProgress(it, readerChapter.chapter, page.index, finished) }
        }
    }

    private suspend fun onChapterReadComplete(readerChapter: ReaderChapter) {
        readerChapter.chapter.read = true
        readerChapter.chapter.url.let(readingSessionTimer::markCompleted)
        refreshChapterEnd()
        updateTrackChapterAfterReading(readerChapter)
        deleteChapterIfNeeded(readerChapter)

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead().get()
            .contains(LibraryPreferences.MARK_DUPLICATE_READ_CHAPTER_READ_EXISTING)
        if (!markDuplicateAsRead) return

        val duplicateUnreadChapters = unfilteredChapterList
            .mapNotNull { chapter ->
                if (
                    !chapter.read &&
                    chapter.isRecognizedNumber &&
                    chapter.chapter_number == readerChapter.chapter.chapter_number
                ) {
                    ChapterUpdate(id = chapter.id!!, read = true)
                } else {
                    null
                }
            }
        updateChapter.awaitAll(duplicateUnreadChapters)
    }

    /** Starts timing the current chapter for stats when the reader comes into view. */
    fun resumeReadingSession() {
        val target = getCurrentChapter()?.let(::readingSessionTarget) ?: return
        saveReadingSession(readingSessionTimer.onActivity(target, null, System.currentTimeMillis()))
    }

    /** Stops timing for stats when the reader leaves view, and saves what was read. */
    fun pauseReadingSession() {
        saveReadingSession(readingSessionTimer.stop(System.currentTimeMillis()))
    }

    private fun readingSessionTarget(readerChapter: ReaderChapter): ReadingSessionTimer.Target? {
        val manga = manga ?: return null
        val chapter = readerChapter.chapter
        readingSessionTarget?.takeIf { it.chapterUrl == chapter.url && it.mangaUrl == manga.url }?.let { return it }
        return ReadingSessionTimer.Target(
            mangaSource = manga.source,
            mangaUrl = manga.url,
            mangaTitle = manga.title,
            seriesType = manga.seriesType(sourceManager = sourceManager),
            chapterUrl = chapter.url,
            chapterNumber = chapter.chapter_number.toDouble(),
        ).also { readingSessionTarget = it }
    }

    private fun saveReadingSession(session: ReadingSession?) {
        if (session == null || preferences.incognitoMode().get()) return
        viewModelScope.launchNonCancellableIO {
            try {
                insertReadingSession.await(session)
                // Once today's reading is enough to keep the streak going, the reminder no longer applies
                val zone = ZoneId.systemDefault()
                if (Streak.counts(getReadingSessions.awaitOn(LocalDate.now(zone), zone).sumOf { it.duration })) {
                    StreakReminder.dismiss(Injekt.get<Application>())
                }
            } catch (e: Exception) {
                Logger.e(e) { "Unable to save reading session" }
                return@launchNonCancellableIO
            }
            try {
                MilestoneNotifier.check(Injekt.get<Application>())
            } catch (e: Exception) {
                Logger.e(e) { "Unable to check reading milestones" }
            }
        }
    }

    /**
     * Works out the goal progress, streak and milestones for the page between chapters, counting the chapter
     * being read, which isn't saved until the reader moves on. Called as a chapter is finished, and again when
     * the page between chapters comes into view, for the time spent on the last page.
     */
    fun refreshChapterEnd() {
        val manga = manga ?: return
        if (!preferences.chapterEndProgress().get()) {
            mutableChapterEnd.value = null
            return
        }
        chapterEndJob?.cancel()
        chapterEndJob = viewModelScope.launchIO {
            try {
                val now = System.currentTimeMillis()
                val current = readingSessionTimer.current(now)?.takeUnless { preferences.incognitoMode().get() }
                val saved = getReadingSessions.awaitAll()
                val status = ChapterEndStatus.calculate(
                    saved = saved,
                    current = current,
                    goal = ReadingGoal.decode(preferences.readingGoal().get()),
                    mangaSource = manga.source,
                    mangaUrl = manga.url,
                    since = openedAt,
                    now = Instant.ofEpochMilli(now),
                    zone = ZoneId.systemDefault(),
                    firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
                    finished = Injekt.get<GetFinishedSeries>().await(saved + listOfNotNull(current)),
                )
                val chapterUrl = current?.chapterUrl ?: getCurrentChapter()?.chapter?.url.orEmpty()
                val milestones = status.milestones.filter { milestoneChapters.getOrPut(it.key) { chapterUrl } == chapterUrl }
                mutableChapterEnd.value = status.copy(milestones = milestones).takeUnless { it.isEmpty }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.w(e) { "Could not work out reading goal progress" }
            }
        }
    }

    fun restartReadTimer() {
        historyTimer.start(android.os.SystemClock.elapsedRealtime())
    }

    fun flushReadTimer() {
        val duration = historyTimer.stop(android.os.SystemClock.elapsedRealtime()) ?: return
        val chapterId = getCurrentChapter()?.chapter?.id ?: return
        if (preferences.incognitoMode().get()) return
        val lastRead = System.currentTimeMillis()
        viewModelScope.launchNonCancellableIO {
            upsertHistory.await(chapterId, lastRead, duration)
        }
    }

    /**
     * Called from the activity to preload the given [chapter].
     */
    suspend fun preloadChapter(chapter: ReaderChapter) {
        preload(chapter)
    }

    /**
     * Returns the currently active chapter.
     */
    fun getCurrentChapter(): ReaderChapter? {
        return state.value.viewerChapters?.currChapter
    }

    fun getChapterUrl(mainChapter: Chapter? = null): String? {
        val manga = manga ?: return null
        val source = getSource() ?: return null
        val chapter = mainChapter ?: getCurrentChapter()?.chapter ?: return null
        val chapterUrl = try { source.getChapterUrl(chapter) } catch (_: Exception) { null }
        return chapterUrl.takeIf { !it.isNullOrBlank() }
            ?: try { source.getChapterUrl(manga, chapter) } catch (_: Exception) { null }
    }

    fun getSource() = manga?.source?.let { sourceManager.getOrStub(it) } as? HttpSource

    /**
     * Returns the viewer position used by this manga or the default one.
     */
    fun getMangaReadingMode(): Int {
        val manga = manga ?: return preferences.defaultReadingMode().get()
        val selection = manga.resolveReadingMode(preferences.defaultReadingMode(manga.source))
        selection.initialFlags?.let { flags ->
            manga.viewer_flags = flags
            viewModelScope.launchIO { updateManga.await(MangaUpdate(manga.id!!, viewerFlags = flags)) }
        }
        return selection.effective
    }

    /**
     * Updates the viewer position for the open manga.
     */
    fun setMangaReadingMode(readingModeType: Int) {
        longStripDetectionJob?.cancel()
        viewModelScope.launchIO { updateMangaReadingMode(readingModeType) }
    }

    private suspend fun updateMangaReadingMode(readingModeType: Int) {
        val manga = manga ?: return
        if (manga.viewer_flags == -1) manga.viewer_flags = 0
        manga.readingModeType = readingModeType
        updateManga.await(MangaUpdate(manga.id!!, viewerFlags = manga.viewer_flags))
        val currChapters = state.value.viewerChapters
        if (currChapters != null) {
            // Save current page
            val currChapter = currChapters.currChapter
            currChapter.requestedPage = currChapter.chapter.last_page_read

            mutableState.update {
                it.copy(
                    manga = getManga.awaitById(manga.id!!),
                    viewerChapters = currChapters,
                )
            }
            eventChannel.send(Event.ReloadMangaAndChapters)
        }
    }

    /**
     * Switches the series to long strip once the loaded pages of [chapter] show its art running
     * from one page into the next, which catches webtoons whose source tags don't say so.
     */
    private fun detectLongStrip(chapter: ReaderChapter) {
        val pages = chapter.pages ?: return
        if (pages.size < 2) return
        val detector = LongStripDetector()
        longStripDetectionJob = viewModelScope.launchIO {
            val isLongStrip = pages
                .map { page -> page.statusFlow.filter { it == Page.State.Ready }.take(1).map { page } }
                .merge()
                .take(LongStripDetector.MAX_PAGES)
                .map { detector.add(it) }
                .firstOrNull { it != null }
            Logger.d { "Long strip detection: $isLongStrip" }
            if (isLongStrip != true) return@launchIO
            val manga = manga ?: return@launchIO
            // Downloaded pages can be read before the reader has replaced the unset -1
            if (manga.viewer_flags != -1 && manga.readingModeType != 0) return@launchIO
            updateMangaReadingMode(ReadingModeType.LONG_STRIP.flagValue)
            eventChannel.send(Event.LongStripDetected)
        }
    }

    /**
     * Returns the orientation type used by this manga or the default one.
     */
    fun getMangaOrientationType(): Int {
        val default = preferences.defaultOrientationType().get()
        return when (manga?.orientationType) {
            OrientationType.DEFAULT.flagValue -> default
            else -> manga?.orientationType ?: default
        }
    }

    /**
     * Updates the orientation type for the open manga.
     */
    fun setMangaOrientationType(rotationType: Int) {
        val manga = manga ?: return
        this.manga?.orientationType = rotationType

        Logger.i { "Manga orientation is ${manga.orientationType}" }

        viewModelScope.launchIO {
            updateManga.await(MangaUpdate(manga.id!!, viewerFlags = manga.viewer_flags))
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                mutableState.update {
                    it.copy(
                        manga = getManga.awaitById(manga.id!!),
                        viewerChapters = currChapters,
                    )
                }
                eventChannel.send(Event.SetOrientation(getMangaOrientationType()))
                eventChannel.send(Event.ReloadViewerChapters)
            }
        }
    }

    /**
     * Saves the image of this [page] on the pictures directory and notifies the UI of the result.
     * There's also a notification to allow sharing the image somewhere else or deleting it.
     */
    fun saveImage(page: ReaderPage) {
        if (page.status !is Page.State.Ready) return
        val manga = manga ?: return
        val context = Injekt.get<Application>()

        // Pictures directory.
        val baseDir = storageManager.getPagesDirectory() ?: return
        val destDir = if (preferences.folderPerManga().get()) {
            baseDir.createDirectory(DiskUtil.buildValidFilename(manga.title))
        } else {
            baseDir
        } ?: return

        val notifier = SaveImageNotifier(context.localeContext)
        notifier.onClear()

        // Copy file in background.
        viewModelScope.launchNonCancellableIO {
            try {
                val file = pageSaver.save(page, destDir, manga)
                DiskUtil.scanMedia(context, file)
                notifier.onComplete(file)
                eventChannel.send(Event.SavedImage(SaveImageResult.Success(file)))
            } catch (e: Exception) {
                notifier.onError(e.message)
                eventChannel.send(Event.SavedImage(SaveImageResult.Error(e)))
            }
        }
    }

    fun saveImages(firstPage: ReaderPage, secondPage: ReaderPage, isLTR: Boolean, @ColorInt bg: Int) {
        viewModelScope.launchNonCancellableIO {
            if (firstPage.status !is Page.State.Ready) return@launchNonCancellableIO
            if (secondPage.status !is Page.State.Ready) return@launchNonCancellableIO
            val manga = manga ?: return@launchNonCancellableIO
            val context = Injekt.get<Application>()

            // Pictures directory.
            val baseDir = storageManager.getPagesDirectory() ?: return@launchNonCancellableIO
            val destDir = if (preferences.folderPerManga().get()) {
                baseDir.createDirectory(DiskUtil.buildValidFilename(manga.title))
            } else {
                baseDir
            } ?: return@launchNonCancellableIO

            val notifier = SaveImageNotifier(context.localeContext)
            notifier.onClear()

            try {
                val file = pageSaver.saveSpread(firstPage, secondPage, isLTR, bg, destDir, manga)
                DiskUtil.scanMedia(context, file)
                notifier.onComplete(file)
                eventChannel.send(Event.SavedImage(SaveImageResult.Success(file)))
            } catch (e: Exception) {
                notifier.onError(e.message)
                eventChannel.send(Event.SavedImage(SaveImageResult.Error(e)))
            }
        }
    }

    fun favouriteOf(page: ReaderPage): FavouritePage? = favourites.find {
        it.page == page.index && isSameChapter(it, page.chapter.chapter)
    }

    /** Adds [page] to the favourite pages, or removes it if it's one already. */
    fun toggleFavourite(page: ReaderPage) {
        val manga = manga ?: return
        val existing = favouriteOf(page)
        if (existing == null && page.status !is Page.State.Ready) return
        val bookmarks = Injekt.get<TrackManager>().kavitaBookmarks
        viewModelScope.launchNonCancellableIO {
            try {
                if (existing != null) {
                    favouritePages.remove(existing, onServer = bookmarks.accepts(manga.source))
                } else {
                    val chapter = page.chapter.chapter
                    val favourite = FavouritePage(
                        source = manga.source,
                        mangaUrl = manga.url,
                        mangaTitle = manga.title,
                        chapterUrl = chapter.url,
                        chapterName = chapter.preferredChapterName(Injekt.get<Application>(), manga, preferences),
                        page = page.index,
                        createdAt = System.currentTimeMillis(),
                    )
                    favouritePages.add(favourite, page.stream)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.e(e) { "Could not change a favourite page" }
                eventChannel.send(Event.FavouriteChanged(added = null))
                return@launchNonCancellableIO
            }
            eventChannel.send(Event.FavouriteChanged(added = existing == null))
            if (bookmarks.accepts(manga.source) && !bookmarks.sync(manga.source)) {
                DelayedTrackingUpdateJob.setupTask(preferences.context)
            }
        }
    }

    /**
     * Shares the image of this [page] and notifies the UI with the path of the file to share.
     * The image must be first copied to the internal partition because there are many possible
     * formats it can come from, like a zipped chapter, in which case it's not possible to directly
     * get a path to the file and it has to be decompresssed somewhere first. Only the last shared
     * image will be kept so it won't be taking lots of internal disk space.
     */
    fun shareImage(page: ReaderPage) {
        if (page.status !is Page.State.Ready) return
        val manga = manga ?: return
        val context = Injekt.get<Application>()

        val destDir = UniFile.fromFile(context.cacheDir)!!.createDirectory("shared_image")!!

        viewModelScope.launchNonCancellableIO {
            val file = pageSaver.save(page, destDir, manga)
            eventChannel.send(Event.ShareImage(file, page))
        }
    }

    fun shareImages(firstPage: ReaderPage, secondPage: ReaderPage, isLTR: Boolean, @ColorInt bg: Int) {
        viewModelScope.launchNonCancellableIO {
            if (firstPage.status !is Page.State.Ready) return@launchNonCancellableIO
            if (secondPage.status !is Page.State.Ready) return@launchNonCancellableIO
            val manga = manga ?: return@launchNonCancellableIO
            val context = Injekt.get<Application>()

            try {
                val destDir = UniFile.fromFile(context.cacheDir)!!.createDirectory("shared_image")!!
                val file = pageSaver.saveSpread(firstPage, secondPage, isLTR, bg, destDir, manga)
                eventChannel.send(Event.ShareImage(file, firstPage, secondPage))
            } catch (e: Exception) {
                Logger.e(e) { "Could not share both pages" }
            }
        }
    }

    /**
     * Sets the image of this [page] as cover and notifies the UI of the result.
     */
    fun setAsCover(page: ReaderPage) {
        if (page.status !is Page.State.Ready) return
        val manga = manga ?: return
        val stream = page.stream ?: return

        viewModelScope.launchNonCancellableIO {
            val result = try {
                if (manga.isLocal()) {
                    coverCache.deleteFromCache(manga)
                    LocalSource.updateCover(manga, stream())
                    manga.updateCoverLastModified()
                    MR.strings.cover_updated
                    SetAsCoverResult.Success
                } else {
                    if (manga.favorite) {
                        coverCache.setCustomCoverToCache(manga, stream())
                        manga.updateCoverLastModified()
                        SetAsCoverResult.Success
                    } else {
                        SetAsCoverResult.AddToLibraryFirst
                    }
                }
            } catch (e: Exception) {
                SetAsCoverResult.Error
            }
            eventChannel.send(Event.SetCoverResult(result))
        }
    }

    /**
     * Results of the set as cover feature.
     */
    enum class SetAsCoverResult {
        Success, AddToLibraryFirst, Error
    }

    /**
     * Results of the save image feature.
     */
    sealed class SaveImageResult {
        class Success(val file: UniFile) : SaveImageResult()
        class Error(val error: Throwable) : SaveImageResult()
    }

    /**
     * Starts the service that updates the last chapter read in sync services. This operation
     * will run in a background thread and errors are ignored.
     */
    private fun updateTrackChapterAfterReading(readerChapter: ReaderChapter) {
        if (!preferences.autoUpdateTrack().get() || preferences.incognitoMode().get()) return

        launchIO {
            val newChapterRead = readerChapter.chapter.chapter_number
            val errors = updateTrackChapterRead(preferences, manga?.id, newChapterRead, true)
            if (errors.isNotEmpty()) {
                eventChannel.send(Event.ShareTrackingError(errors))
            }
        }
    }

    /**
     * Enqueues this [chapter] to be deleted when [deletePendingChapters] is called. The download
     * manager handles persisting it across process deaths.
     */
    private fun enqueueDeleteReadChapters(chapter: ReaderChapter) {
        if (!chapter.chapter.read) return
        val manga = manga ?: return

        viewModelScope.launchNonCancellableIO {
            downloadManager.enqueueDeleteChapters(listOf(chapter.chapter), manga)
        }
    }

    /**
     * Deletes all the pending chapters. This operation will run in a background thread and errors
     * are ignored.
     */
    private fun deletePendingChapters() {
        viewModelScope.launchNonCancellableIO {
            downloadManager.deletePendingChapters()
        }
    }

    data class State(
        val manga: Manga? = null,
        val viewerChapters: ViewerChapters? = null,
        val isLoadingAdjacentChapter: Boolean = false,
        val lastPage: Int? = null,
    )

    sealed class Event {
        object ReloadViewerChapters : Event()
        object ReloadMangaAndChapters : Event()
        object LongStripDetected : Event()
        data class SetOrientation(val orientation: Int) : Event()
        data class SetCoverResult(val result: SetAsCoverResult) : Event()

        /** Null if it couldn't be changed */
        data class FavouriteChanged(val added: Boolean?) : Event()
        data class SavedImage(val result: SaveImageResult) : Event()
        data class ShareImage(val file: UniFile, val page: ReaderPage, val extraPage: ReaderPage? = null) : Event()
        data class ShareTrackingError(val errors: List<Pair<TrackService, String?>>) : Event()
    }
}
