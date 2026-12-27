package eu.kanade.tachiyomi.data.track.kavita

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.track.LinkedSeries
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.sourcePreferences
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import uy.kohesive.injekt.injectLazy
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.manga.interactor.GetManga
import yokai.domain.manga.models.MangaCover

/**
 * Reading lists made on a Kavita server, such as the issues of a crossover in order. The reader shows the issues in a
 * row from one series, then offers the next one on the list, whichever series it's from.
 */
class KavitaReadingLists(private val trackManager: TrackManager) {
    private val getManga: GetManga by injectLazy()
    private val getChapter: GetChapter by injectLazy()

    /** The list being read, passed along from one series to the next. */
    data class Session(val id: Int, val title: String)

    /** A chapter on a list, with whether it's been read in the app or on the server. */
    class Entry(val item: ReadingListItemDto, val read: Boolean, val cover: MangaCover?) {
        val isStarted get() = !read && item.pagesRead > 0
    }

    private val api get() = trackManager.kavita.api

    /** Lists already fetched, by source and list ID, so moving on to the next series doesn't fetch them again */
    private val fetched = ConcurrentHashMap<Pair<Long, Int>, List<ReadingListItemDto>>()

    private class Server(val apiUrl: String, val apiKey: String)

    private fun server(sourceId: Long): Server? {
        val source: Source = trackManager.sourceManager.get(sourceId) ?: return null
        if (source !is ConfigurableSource || !trackManager.kavita.accept(source)) return null
        val preferences = source.sourcePreferences()
        val apiUrl = preferences.getString("APIURL", "").orEmpty().trimEnd('/')
        if (apiUrl.isEmpty()) return null
        return Server(KavitaApi.getApiFromUrl("$apiUrl/"), preferences.getString("APIKEY", "").orEmpty())
    }

    /** The lists on the server this Kavita source points at, with the most recently changed first. */
    suspend fun lists(sourceId: Long): List<ReadingListDto> =
        server(sourceId)?.let { api.getReadingLists(it.apiUrl) }.orEmpty().filter { it.itemCount > 0 }

    fun listCover(sourceId: Long, list: ReadingListDto): MangaCover? =
        cover(sourceId, "readinglist-cover?readingListId=${list.id}")

    private fun cover(sourceId: Long, path: String): MangaCover? = server(sourceId)?.takeIf { it.apiKey.isNotBlank() }?.let {
        MangaCover(
            mangaId = null,
            sourceId = sourceId,
            url = "${it.apiUrl}/image/$path&apiKey=${it.apiKey}",
            lastModified = 0L,
            inLibrary = false,
        )
    }

    /** The chapters on a list, in order, fetched again from the server. */
    suspend fun entries(sourceId: Long, listId: Int): List<Entry> {
        val apiUrl = server(sourceId)?.apiUrl ?: return emptyList()
        val items = fetch(sourceId, listId)
        // Chapters read in the app may not have reached the server yet
        val readInApp = items.map { it.seriesId }.distinct().flatMapTo(mutableSetOf()) { seriesId ->
            val mangaId = getManga.awaitByUrlAndSource(seriesUrl(apiUrl, seriesId), sourceId)?.id ?: return@flatMapTo emptyList()
            getChapter.awaitAll(mangaId, false).filter { it.read }.mapNotNull { KavitaApi.chapterId(it.url) }
        }
        return items.map {
            Entry(it, it.isRead || it.chapterId in readInApp, cover(sourceId, "chapter-cover?chapterId=${it.chapterId}"))
        }
    }

    private suspend fun fetch(sourceId: Long, listId: Int): List<ReadingListItemDto> {
        val apiUrl = server(sourceId)?.apiUrl ?: return emptyList()
        return readable(api.getReadingListItems(apiUrl, listId)).also { fetched[sourceId to listId] = it }
    }

    private suspend fun items(sourceId: Long, listId: Int) = fetched[sourceId to listId] ?: fetch(sourceId, listId)

    private fun seriesUrl(apiUrl: String, seriesId: Int) = "$apiUrl/Series/$seriesId"

    /** The chapter in the app for [item], adding its series to the database if it isn't there. */
    suspend fun open(sourceId: Long, item: ReadingListItemDto, session: Session): LinkedSeries.Next? {
        val apiUrl = server(sourceId)?.apiUrl ?: return null
        val related = trackManager.kavitaRelated
        val series = related.seriesFor(sourceId, seriesUrl(apiUrl, item.seriesId), item.seriesName.orEmpty())
        val chapter = related.chaptersOf(series) { chapters -> chapters.any { it.isFor(item) } }.find { it.isFor(item) }
            ?: return null
        return LinkedSeries.Next(series, chapter, trackManager.kavita.nameRes(), readingList = session)
    }

    private fun Chapter.isFor(item: ReadingListItemDto) = KavitaApi.chapterId(url) == item.chapterId

    /**
     * The chapters of [manga] to read in one go around [current]: those next to it on the list, in the list's order.
     * Only [current] if the list can't be fetched.
     */
    suspend fun chaptersAround(manga: Manga, current: Chapter, chapters: List<Chapter>, session: Session): List<Chapter> {
        val run = try {
            KavitaApi.chapterId(current.url)?.let { runAround(items(manga.source, session.id), it) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not get reading list ${session.id}" }
            null
        }.orEmpty()
        val byId = chapters.associateBy { KavitaApi.chapterId(it.url) }
        return run.mapNotNull { byId[it.chapterId] }.takeIf { found -> found.any { it.id == current.id } } ?: listOf(current)
    }

    /** The first unread chapter on the list after [current], or null at the end or if the server can't be reached. */
    suspend fun nextChapter(manga: Manga, current: Chapter, session: Session): LinkedSeries.Next? = try {
        KavitaApi.chapterId(current.url)?.let { unreadAfter(items(manga.source, session.id), it) }.orEmpty()
            .firstNotNullOfOrNull { item -> open(manga.source, item, session)?.takeIf { !it.chapter.read } }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Logger.w(e) { "Could not find the next chapter on reading list ${session.id}" }
        null
    }

    internal companion object {
        /** EPUBs are left out, as they can't be opened. */
        fun readable(items: List<ReadingListItemDto>) =
            items.filter { it.seriesFormat != KavitaApi.EPUB_FORMAT }.sortedBy { it.order }

        fun runAround(items: List<ReadingListItemDto>, chapterId: Int): List<ReadingListItemDto> {
            val position = items.indexOfFirst { it.chapterId == chapterId }
            if (position == -1) return emptyList()
            val seriesId = items[position].seriesId
            val before = items.subList(0, position).takeLastWhile { it.seriesId == seriesId }
            val after = items.subList(position, items.size).takeWhile { it.seriesId == seriesId }
            return (before + after).distinctBy { it.chapterId }
        }

        fun unreadAfter(items: List<ReadingListItemDto>, chapterId: Int): List<ReadingListItemDto> {
            val position = items.indexOfFirst { it.chapterId == chapterId }
            return if (position == -1) emptyList() else items.drop(position + 1).filter { !it.isRead }
        }
    }
}
