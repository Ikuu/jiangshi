package eu.kanade.tachiyomi.data.track.kavita

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.data.track.LinkedSeries
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.sourcePreferences
import eu.kanade.tachiyomi.util.chapter.ChapterSort
import eu.kanade.tachiyomi.util.chapter.syncChaptersWithSource
import kotlinx.coroutines.CancellationException
import uy.kohesive.injekt.injectLazy
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.chapter.interactor.UpdateChapter
import yokai.domain.manga.interactor.GetManga
import yokai.domain.manga.interactor.InsertManga
import yokai.domain.manga.interactor.UpdateManga
import yokai.domain.manga.models.MangaCover
import yokai.domain.manga.models.cover

/**
 * Series Kavita relates to a Kavita series, such as its sequels, prequels and spin-offs, as set on the server.
 * They're listed from the series page, and after the last chapter of a series the page between chapters
 * offers its sequel. A related series doesn't need to be in the library: it's added to the database when
 * opened, as series being browsed are.
 */
class KavitaRelatedSeries(private val trackManager: TrackManager) {
    private val getManga: GetManga by injectLazy()
    private val insertManga: InsertManga by injectLazy()
    private val updateManga: UpdateManga by injectLazy()
    private val getChapter: GetChapter by injectLazy()
    private val updateChapter: UpdateChapter by injectLazy()

    /** A series related to another on the same Kavita server, with how far it's been read there. */
    class Related(
        val relation: KavitaRelation,
        val url: String,
        val title: String,
        val pages: Int,
        val pagesRead: Int,
        val coverUrl: String? = null,
    ) {
        val isRead get() = pages > 0 && pagesRead >= pages
        val isStarted get() = pagesRead > 0

        /** How far it's been read on the server, from 0 to 1. */
        val progress get() = if (pages > 0) (pagesRead.toFloat() / pages).coerceIn(0f, 1f) else 0f

        /** The cover to show, set by [KavitaRelatedSeries.related]: the saved series' own if it's in the database. */
        var cover: MangaCover? = null
            internal set
    }

    private val kavita get() = trackManager.kavita

    private fun isKavita(manga: Manga) = kavita.accept(trackManager.sourceManager.getOrStub(manga.source))

    /**
     * The series Kavita relates to [manga], prequels and sequels first, with their covers. Empty for series from
     * elsewhere. A series already in the database shows the cover saved there, which may be a custom one.
     */
    suspend fun related(manga: Manga): List<Related> {
        if (!isKavita(manga)) return emptyList()
        val apiKey = (trackManager.sourceManager.get(manga.source) as? ConfigurableSource)
            ?.sourcePreferences()?.getString("APIKEY", "")
        return kavita.api.getRelatedSeries(manga.url, apiKey).onEach { related ->
            val saved = getManga.awaitByUrlAndSource(related.url, manga.source)
            related.cover = when {
                saved != null && !saved.thumbnail_url.isNullOrBlank() -> saved.cover()
                related.coverUrl != null -> MangaCover(
                    mangaId = saved?.id,
                    sourceId = manga.source,
                    url = related.coverUrl,
                    lastModified = 0L,
                    inLibrary = false,
                )
                else -> null
            }
        }
    }

    /** The series in the database for [related], on the same server as [manga], adding it if it isn't there yet. */
    suspend fun seriesFor(manga: Manga, related: Related): Manga = seriesFor(manga.source, related.url, related.title)

    internal suspend fun seriesFor(sourceId: Long, url: String, title: String): Manga {
        getManga.awaitByUrlAndSource(url, sourceId)?.let { return it }
        val series = Manga.create(url, title, sourceId)
        series.id = insertManga.await(series)
        return series
    }

    /**
     * The chapter to start the sequel to [manga] with, once its last chapter is read: the first one not read in
     * the app or on the server, picking up at the page reached there. A sequel already read on the server is
     * skipped for the next, if there's more than one. Null when [manga] isn't from Kavita, has no sequel, or the
     * server can't be reached.
     */
    suspend fun sequelChapter(manga: Manga): LinkedSeries.Next? {
        if (!isKavita(manga)) return null
        return try {
            val sequels = kavita.api.getRelatedSeries(manga.url).filter { it.relation == KavitaRelation.Sequel && !it.isRead }
            sequels.firstNotNullOfOrNull { related ->
                val sequel = seriesFor(manga, related)
                startingChapter(sequel)?.let { LinkedSeries.Next(sequel, it, kavita.nameRes(), isSequel = true) }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not find a sequel to ${manga.url}" }
            null
        }
    }

    /**
     * The chapters of [series], with what's been read on the server. A series in the library has its chapters kept
     * up to date already, so they're only fetched if there are none or they aren't [enough]. Any other is fetched
     * from the server, along with its details the first time.
     */
    internal suspend fun chaptersOf(series: Manga, enough: (List<Chapter>) -> Boolean = { true }): List<Chapter> {
        val mangaId = series.id ?: return emptyList()
        var chapters = getChapter.awaitAll(mangaId, false)
        if (!series.favorite || chapters.isEmpty() || !enough(chapters)) {
            val source = trackManager.sourceManager.get(series.source) ?: return emptyList()
            val update = source.getMangaUpdate(
                manga = series.copy(),
                chapters = chapters,
                fetchDetails = !series.initialized,
                fetchChapters = true,
            )
            if (!series.initialized) {
                series.copyFrom(update.manga)
                series.initialized = true
                updateManga.await(series.toMangaUpdate())
            }
            if (update.chapters.isNotEmpty()) syncChaptersWithSource(update.chapters, series, source)
            chapters = getChapter.awaitAll(mangaId, false)
        }
        val layout = kavita.api.getSeriesLayout(series.url)
        val changed = layout.applyProgress(chapters, kavita.pendingChapterIds(mangaId))
        if (changed.isNotEmpty()) updateChapter.awaitAll(changed.map { it.toProgressUpdate() })
        return chapters
    }

    /** Where to start reading [sequel]. */
    private suspend fun startingChapter(sequel: Manga): Chapter? {
        val chapters = chaptersOf(sequel)
        return ChapterSort(sequel).getNextUnreadChapter(chapters, andFiltered = false)
    }
}
