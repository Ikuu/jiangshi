package eu.kanade.tachiyomi.data.favourites

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.track.kavita.KavitaApi
import eu.kanade.tachiyomi.util.storage.DiskUtil
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.flow.Flow
import yokai.data.DatabaseHandler

/** A page saved from the reader. [page] counts from 0. */
data class FavouritePage(
    val source: Long,
    val mangaUrl: String,
    val mangaTitle: String,
    val chapterUrl: String,
    val chapterName: String,
    val page: Int,
    val createdAt: Long,
    val state: State = State.LOCAL,
) {
    /** Whether the server has it, for sources that keep bookmarked pages. */
    enum class State { LOCAL, ON_SERVER, REMOVING }

    companion object {
        @Suppress("LongParameterList")
        fun mapper(
            source: Long,
            mangaUrl: String,
            mangaTitle: String,
            chapterUrl: String,
            chapterName: String,
            page: Long,
            createdAt: Long,
            state: Long,
        ) = FavouritePage(
            source, mangaUrl, mangaTitle, chapterUrl, chapterName, page.toInt(), createdAt,
            State.entries.getOrElse(state.toInt()) { State.LOCAL },
        )
    }
}

/** Whether [page] is from [chapter] of its series. Kavita's chapters go by ID, as pages bookmarked there have no URL. */
fun isSameChapter(page: FavouritePage, chapter: Chapter): Boolean =
    page.chapterUrl == chapter.url ||
        KavitaApi.chapterId(page.chapterUrl)?.let { it == KavitaApi.chapterId(chapter.url) } == true

/** Favourite pages, with a copy of each one's image in [directory] so they can be looked at offline. */
class FavouritePages(private val directory: File, private val handler: DatabaseHandler) {

    fun subscribe(): Flow<List<FavouritePage>> =
        handler.subscribeToList { favourite_pagesQueries.getAll(FavouritePage::mapper) }

    fun subscribe(source: Long, mangaUrl: String): Flow<List<FavouritePage>> =
        handler.subscribeToList { favourite_pagesQueries.getByManga(source, mangaUrl, FavouritePage::mapper) }

    suspend fun getAll(): List<FavouritePage> = handler.awaitList { favourite_pagesQueries.getAll(FavouritePage::mapper) }

    /** Every page from [source], with those waiting to be removed from its server. */
    suspend fun getForSync(source: Long): List<FavouritePage> =
        handler.awaitList { favourite_pagesQueries.getBySource(source, FavouritePage::mapper) }

    /** Sources with changes their server hasn't had. Sources without one always count. */
    suspend fun waitingSources(): List<Long> = handler.awaitList { favourite_pagesQueries.getWaitingSources() }

    /** Saves a page with its image, if there is one. */
    suspend fun add(page: FavouritePage, image: (() -> InputStream)?) {
        image?.let { saveImage(page, it) }
        handler.await {
            favourite_pagesQueries.insert(
                page.source, page.mangaUrl, page.mangaTitle, page.chapterUrl, page.chapterName, page.page.toLong(),
                page.createdAt, page.state.ordinal.toLong(),
            )
        }
    }

    /** Adds pages from a backup or a server, leaving any that are here already, or waiting to be removed. */
    suspend fun addMissing(pages: List<FavouritePage>) = handler.await(inTransaction = true) {
        pages.forEach {
            favourite_pagesQueries.insertMissing(
                it.source, it.mangaUrl, it.mangaTitle, it.chapterUrl, it.chapterName, it.page.toLong(), it.createdAt,
                it.state.ordinal.toLong(),
            )
        }
    }

    /** Removes a page. With [onServer] it's hidden, and kept until it has been removed there too. */
    suspend fun remove(page: FavouritePage, onServer: Boolean) {
        if (onServer) setState(page, FavouritePage.State.REMOVING) else delete(page)
    }

    /** Changes the state from what [page] has, unless it has changed since. */
    suspend fun setState(page: FavouritePage, state: FavouritePage.State) {
        handler.await {
            favourite_pagesQueries.updateState(
                newState = state.ordinal.toLong(), source = page.source, mangaUrl = page.mangaUrl,
                chapterUrl = page.chapterUrl, page = page.page.toLong(), oldState = page.state.ordinal.toLong(),
            )
        }
    }

    /** Deletes a page with its image, unless its state has changed since. */
    suspend fun delete(page: FavouritePage) {
        handler.await {
            favourite_pagesQueries.deleteInState(
                page.source, page.mangaUrl, page.chapterUrl, page.page.toLong(), page.state.ordinal.toLong(),
            )
        }
        val kept = getForSync(page.source)
            .any { it.mangaUrl == page.mangaUrl && it.chapterUrl == page.chapterUrl && it.page == page.page }
        if (!kept) image(page).delete()
    }

    /** Where the page's image is, if it has been saved. */
    fun image(page: FavouritePage) =
        File(directory, DiskUtil.hashKeyForDisk("${page.source}|${page.mangaUrl}|${page.chapterUrl}|${page.page}"))

    fun saveImage(page: FavouritePage, image: () -> InputStream) {
        directory.mkdirs()
        val file = image(page)
        val partial = File(directory, "${file.name}.tmp")
        try {
            image().use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(partial.renameTo(file)) { "Could not save the image" }
        } finally {
            partial.delete()
        }
    }
}
