package eu.kanade.tachiyomi.data.track.kavita

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.ServerStatus
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.system.withIOContext
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import uy.kohesive.injekt.injectLazy

class KavitaApi internal constructor(private val client: OkHttpClient, interceptor: Interceptor) {

    private val json: Json by injectLazy()

    /** Where each chapter sits on the server, keyed by Kavita chapter ID, so page updates don't look it up every time */
    private val progressTargets = ConcurrentHashMap<Int, ProgressDto>()

    private val authClient = client.newBuilder()
        .dns(Dns.SYSTEM)
        .addInterceptor(interceptor)
        .build()

    /** Signs in to a server with its API key. Sent without a token, as this is what gets one. */
    fun getNewToken(server: Kavita.Server): String {
        val request = POST(
            "${server.apiUrl}/Plugin/authenticate?apiKey=${server.apiKey}&pluginName=Tachiyomi-Kavita",
            body = jsonBody("{}"),
        )
        try {
            return client.newCall(request).execute().use {
                when (it.code) {
                    200 -> it.parseAs<AuthenticationDto>().token
                    401 -> throw IOException("Unauthorized / api key not valid")
                    else -> throw IOException("Error fetching JWT token: HTTP ${it.code}")
                }
            }
        } catch (e: Exception) {
            Logger.w(e) { "Could not sign in to Kavita at ${server.apiUrl}" }
            throw e as? IOException ?: IOException("Could not read Kavita's sign-in response", e)
        }
    }

    private fun getApiVolumesUrl(url: String): String {
        return "${getApiFromUrl(url)}/Series/volumes?seriesId=${getIdFromUrl(url)}"
    }

    /* Strips serie id from URL */
    private fun getIdFromUrl(url: String): Int {
        return url.substringAfterLast("/").toInt()
    }

    private suspend fun getVolumes(url: String): List<VolumeDto> =
        authClient.newCall(GET(getApiVolumesUrl(url))).awaitSuccess().parseAs()

    /** Kavita IDs of the chapters read to the end on the server. */
    suspend fun getReadChapterIds(url: String): Set<Int> = withIOContext { readChapterIds(getVolumes(url)) }

    private fun getLatestChapterRead(url: String): Float {
        val serieId = getIdFromUrl(url)
        val requestUrl = "${getApiFromUrl(url)}/Tachiyomi/latest-chapter?seriesId=$serieId"
        try {
            authClient.newCall(GET(requestUrl)).execute().use {
                if (it.code == 200) {
                    return it.parseAs<ChapterDto>().number!!.replace(",", ".").toFloat()
                }
                if (it.code == 204) {
                    return 0F
                }
            }
        } catch (e: Exception) {
            Logger.w(e) { "Exception getting latest chapter read. Could not get itemRequest: $requestUrl" }
            throw e
        }
        return 0F
    }

    suspend fun getTrackSearch(url: String): TrackSearch = withIOContext {
        try {
            val serieDto: SeriesDto =
                authClient.newCall(GET(url))
                    .awaitSuccess()
                    .parseAs()

            val track = serieDto.toTrack()
            track.apply {
                cover_url = serieDto.thumbnail_url.toString()
                tracking_url = url
                total_chapters = totalChapters(getVolumes(url))

                title = serieDto.name
                status = when (serieDto.pagesRead) {
                    serieDto.pages -> Kavita.COMPLETED
                    0 -> Kavita.UNREAD
                    else -> Kavita.READING
                }
                last_chapter_read = getLatestChapterRead(url)
            }
        } catch (e: Exception) {
            Logger.w(e) { "Could not get item: $url" }
            throw e
        }
    }

    /**
     * Each server's libraries, by API URL, kept for a while: they rarely change, and Statistics looks up the
     * layout of many series at once, which would otherwise fetch the same list for each.
     */
    private val libraries = ConcurrentHashMap<String, Pair<Long, List<LibraryDto>>>()
    private val librariesLock = Mutex()

    private suspend fun getLibraries(apiUrl: String, refresh: Boolean = false): List<LibraryDto> {
        fun cached() = libraries[apiUrl]
            ?.takeIf { (fetchedAt, _) -> !refresh && System.currentTimeMillis() - fetchedAt < LIBRARIES_CACHE_TIME }
            ?.second
        cached()?.let { return it }
        // Series looked up together wait for one fetch rather than each making their own
        return librariesLock.withLock {
            cached() ?: authClient.newCall(GET("$apiUrl/Library/libraries")).awaitSuccess().parseAs<List<LibraryDto>>()
                .also { libraries[apiUrl] = System.currentTimeMillis() to it }
        }
    }

    /** The type of the library with [libraryId], fetching the libraries again if it's one added since they were kept. */
    private suspend fun getLibraryType(apiUrl: String, libraryId: Int): Int? =
        getLibraries(apiUrl).find { it.id == libraryId }?.type
            ?: getLibraries(apiUrl, refresh = true).find { it.id == libraryId }?.type

    /** Library type for each series URL */
    suspend fun getLibraryTypes(urls: List<String>): Map<String, Int> = withIOContext {
        urls.mapNotNull { url ->
            try {
                val series = authClient.newCall(GET(url)).awaitSuccess().parseAs<SeriesDto>()
                getLibraryType(getApiFromUrl(url), series.libraryId)?.let { url to it }
            } catch (e: Exception) {
                Logger.w(e) { "Could not get Kavita library type for $url" }
                null
            }
        }.toMap()
    }

    suspend fun getSeriesLayout(url: String): KavitaSeriesLayout = withIOContext {
        val (libraryType, volumes) = coroutineScope {
            val volumes = async { getVolumes(url) }
            val series = authClient.newCall(GET(url)).awaitSuccess().parseAs<SeriesDto>()
            getLibraryType(getApiFromUrl(url), series.libraryId) to volumes.await()
        }
        val isComic = libraryType == KavitaLibraryTypes.COMIC || libraryType == KavitaLibraryTypes.COMIC_VINE
        KavitaSeriesLayout(
            libraryType = libraryType,
            isComic = isComic,
            chapters = volumes.flatMap { volume ->
                val volumeNumber = volume.minNumber ?: volume.number.toFloat()
                volume.chapters.mapNotNull { chapter ->
                    val id = chapter.id ?: return@mapNotNull null
                    // Same rules as the extension's ChapterType: loose chapters sit in volume -100000,
                    // specials in volume 100000, and a whole-volume file has chapter number -100000
                    val type = when {
                        chapter.isSpecial == true || volumeNumber >= SPECIAL_NUMBER -> KavitaEntryType.Special
                        volumeNumber <= UNNUMBERED_NUMBER -> if (isComic) KavitaEntryType.Issue else KavitaEntryType.Chapter
                        chapter.number == UNNUMBERED_NUMBER.toInt().toString() -> KavitaEntryType.Volume
                        else -> KavitaEntryType.Chapter
                    }
                    id to KavitaChapterInfo(
                        volume = volumeNumber.takeIf { it > UNNUMBERED_NUMBER && it < SPECIAL_NUMBER },
                        number = (chapter.minNumber ?: chapter.number?.toFloatOrNull())
                            .takeIf { type == KavitaEntryType.Chapter || type == KavitaEntryType.Issue },
                        pages = chapter.pages ?: 0,
                        pagesRead = chapter.pagesRead ?: 0,
                        type = type,
                    )
                }
            }.toMap(),
        )
    }

    suspend fun updateProgress(track: Track): Track {
        // A series of whole volumes goes by volume. Kavita takes those as fractions, and drops what's after the volume
        val position = if (track.last_chapter_read >= 1f && isWholeVolumes(getVolumes(track.tracking_url))) {
            "%.5f".format(Locale.ROOT, (track.last_chapter_read.toInt() + 0.5) / VOLUME_SCALE)
        } else {
            track.last_chapter_read.toString()
        }
        val requestUrl = "${getApiFromUrl(track.tracking_url)}/Tachiyomi/mark-chapter-until-as-read?seriesId=${getIdFromUrl(track.tracking_url)}&chapterNumber=$position"
        authClient.newCall(POST(requestUrl, body = "{}".toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())))
            .awaitSuccess()
        return getTrackSearch(track.tracking_url)
    }

    /** Marks chapters read or unread on the server, by their Kavita chapter IDs */
    suspend fun setChaptersRead(seriesUrl: String, chapterIds: List<Int>, read: Boolean) = withIOContext {
        val endpoint = if (read) "mark-multiple-read" else "mark-multiple-unread"
        val body = MarkChaptersReadDto(seriesId = getIdFromUrl(seriesUrl), volumeIds = emptyList(), chapterIds = chapterIds)
        authClient.newCall(POST("${getApiFromUrl(seriesUrl)}/Reader/$endpoint", body = jsonBody(json.encodeToString(body))))
            .awaitSuccess()
            .close()
    }

    /** Saves the page reached in a chapter. Pages count from 0, as they do in the app */
    suspend fun setPageProgress(seriesUrl: String, chapterId: Int, page: Int) = withIOContext {
        val apiUrl = getApiFromUrl(seriesUrl)
        val target = progressTarget(seriesUrl, chapterId)
        authClient.newCall(POST("$apiUrl/Reader/progress", body = jsonBody(json.encodeToString(target.copy(pageNum = page)))))
            .awaitSuccess()
            .close()
    }

    /** The IDs Kavita wants along with a chapter's to save something about one of its pages. */
    private suspend fun progressTarget(seriesUrl: String, chapterId: Int): ProgressDto {
        val apiUrl = getApiFromUrl(seriesUrl)
        return progressTargets[chapterId] ?: run {
            val chapter = authClient.newCall(GET("$apiUrl/Chapter?chapterId=$chapterId")).awaitSuccess().parseAs<ChapterDto>()
            val series = authClient.newCall(GET(seriesUrl)).awaitSuccess().parseAs<SeriesDto>()
            val volumeId = chapter.volumeId?.takeIf { it > 0 }
                ?: throw IOException("Kavita didn't say which volume chapter $chapterId is in")
            ProgressDto(volumeId = volumeId, chapterId = chapterId, pageNum = 0, seriesId = series.id, libraryId = series.libraryId)
                .also { progressTargets[chapterId] = it }
        }
    }

    /** Every page the user has bookmarked. EPUBs' are left out, as they can't be opened. */
    suspend fun getBookmarks(api: String): List<BookmarkDto> = withIOContext {
        authClient.newCall(POST("$api/Reader/all-bookmarks", body = jsonBody(EVERY_SERIES_FILTER)))
            .awaitSuccess()
            .parseAs<List<BookmarkDto>>()
            .filter { it.series?.format != EPUB_FORMAT }
    }

    /** Bookmarks a page, or removes its bookmark. Pages count from 0. */
    suspend fun setBookmark(seriesUrl: String, chapterId: Int, page: Int, bookmarked: Boolean) = withIOContext {
        val target = progressTarget(seriesUrl, chapterId)
        val body = BookmarkDto(page = page, volumeId = target.volumeId, seriesId = target.seriesId, chapterId = chapterId)
        val endpoint = if (bookmarked) "bookmark" else "unbookmark"
        // The defaults have to be sent too, as Kavita requires them
        val json = Json(json) { encodeDefaults = true }
        authClient.newCall(POST("${getApiFromUrl(seriesUrl)}/Reader/$endpoint", body = jsonBody(json.encodeToString(body))))
            .awaitSuccess()
            .close()
    }

    suspend fun getBookmarkImage(api: String, apiKey: String, chapterId: Int, page: Int): Response =
        authClient.newCall(GET("$api/Image/bookmark?chapterId=$chapterId&pageNum=$page&apiKey=$apiKey")).awaitSuccess()

    /**
     * A page of the series the user is partway through on the server, most recently read first. They're
     * listed the way the Kavita extension lists series, so ones already saved in the app are matched.
     * EPUB series are left out, as the extension can't open them, so a page can come back empty while
     * later ones still have series.
     */
    suspend fun getOnDeck(apiUrl: String, apiKey: String, page: Int): MangasPage =
        getSeriesPage(apiUrl, apiKey, page) { api -> "$api/Series/on-deck?libraryId=0" to "{}" }

    /** A page of the series on the user's Want to Read list, listed like [getOnDeck]. */
    suspend fun getWantToRead(apiUrl: String, apiKey: String, page: Int): MangasPage =
        getSeriesPage(apiUrl, apiKey, page) { api -> "$api/want-to-read/v2?" to EVERY_SERIES_FILTER }

    /** Every reading list the user can see, including ones shared by others, most recently changed first. */
    suspend fun getReadingLists(api: String): List<ReadingListDto> = withIOContext {
        val lists = mutableListOf<ReadingListDto>()
        var page = 1
        do {
            val url = "$api/ReadingList/lists?includePromoted=true&sortByLastModified=true" +
                "&PageNumber=${page++}&PageSize=$READING_LIST_PAGE_SIZE"
            val fetched = authClient.newCall(POST(url, body = jsonBody("{}"))).awaitSuccess().parseAs<List<ReadingListDto>>()
            lists += fetched
        } while (fetched.size == READING_LIST_PAGE_SIZE)
        lists
    }

    suspend fun getReadingListItems(api: String, listId: Int): List<ReadingListItemDto> = withIOContext {
        authClient.newCall(GET("$api/ReadingList/items?readingListId=$listId")).awaitSuccess().parseAs()
    }

    /** Fetches a page from a list of series, given the list's URL without its paging and the body to send. */
    private suspend fun getSeriesPage(
        apiUrl: String,
        apiKey: String,
        page: Int,
        list: (api: String) -> Pair<String, String>,
    ): MangasPage = withIOContext {
        val api = getApiFromUrl("${apiUrl.trimEnd('/')}/")
        val (listUrl, body) = list(api)
        val separator = if (listUrl.endsWith("?")) "" else "&"
        val request = POST("$listUrl${separator}PageNumber=$page&PageSize=$SERIES_PAGE_SIZE", body = jsonBody(body))
        authClient.newCall(request).awaitSuccess().use { response ->
            val totalPages = response.header("Pagination")
                ?.let { runCatching { json.decodeFromString<PaginationDto>(it).totalPages }.getOrNull() }
            val series = response.parseAs<List<SeriesDto>>()
            val mangas = series.filter { it.format != EPUB_FORMAT }.map { dto ->
                SManga.create().apply {
                    url = "$api/Series/${dto.id}"
                    title = dto.name
                    if (apiKey.isNotBlank()) thumbnail_url = "$api/image/series-cover?seriesId=${dto.id}&apiKey=$apiKey"
                }
            }
            MangasPage(mangas, totalPages?.let { page < it } ?: (series.size == SERIES_PAGE_SIZE))
        }
    }

    /**
     * Checks a Kavita server: whether it answers, whether it takes the API key, and which version it runs.
     * Goes without the usual sign-in, so a key the server stopped taking shows up here.
     */
    suspend fun checkServer(apiUrl: String, apiKey: String): ServerStatus = withIOContext {
        val api = apiUrl.trimEnd('/')
        try {
            val auth = POST("$api/Plugin/authenticate?apiKey=$apiKey&pluginName=Tachiyomi-Kavita", body = jsonBody("{}"))
            val username = client.newCall(auth).awaitSuccess().parseAs<AuthenticationDto>().username
            // Only for display, so a server that won't say still counts as connected
            val version = try {
                client.newCall(GET("$api/Plugin/version?apiKey=$apiKey")).awaitSuccess()
                    .use { it.body.string() }.trim().trim('"').takeIf { it.isNotEmpty() && it.length < 40 }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            }
            ServerStatus.Connected(version, username)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Kavita server check failed" }
            ServerStatus.of(e)
        }
    }

    /** Whether the series is on the user's Want to Read list. */
    suspend fun isInWantToRead(seriesUrl: String): Boolean = withIOContext {
        val requestUrl = "${getApiFromUrl(seriesUrl)}/want-to-read?seriesId=${getIdFromUrl(seriesUrl)}"
        authClient.newCall(GET(requestUrl)).awaitSuccess().use { it.body.string().trim() == "true" }
    }

    /** Adds the series to the user's Want to Read list, or takes it off. */
    suspend fun setWantToRead(seriesUrl: String, wanted: Boolean) = withIOContext {
        val action = if (wanted) "add-series" else "remove-series"
        val requestUrl = "${getApiFromUrl(seriesUrl)}/want-to-read/$action"
        val body = """{"seriesIds":[${getIdFromUrl(seriesUrl)}]}"""
        authClient.newCall(POST(requestUrl, body = jsonBody(body))).awaitSuccess().close()
    }

    /**
     * The series Kavita relates to this one, such as its sequels and prequels, as the Kavita extension lists
     * them, so ones already saved in the app are matched. EPUB series are left out, as they can't be opened.
     * Covers need [apiKey] to load; without it they're left out.
     */
    suspend fun getRelatedSeries(seriesUrl: String, apiKey: String? = null): List<KavitaRelatedSeries.Related> = withIOContext {
        val api = getApiFromUrl(seriesUrl)
        val requestUrl = "$api/Series/all-related?seriesId=${getIdFromUrl(seriesUrl)}"
        val related = authClient.newCall(GET(requestUrl)).awaitSuccess().parseAs<RelatedSeriesDto>()
        related.byKind().flatMap { (relation, series) ->
            series.filter { it.format != EPUB_FORMAT }.map { dto ->
                KavitaRelatedSeries.Related(
                    relation = relation,
                    url = "$api/Series/${dto.id}",
                    title = dto.name,
                    pages = dto.pages,
                    pagesRead = dto.pagesRead,
                    coverUrl = apiKey?.takeIf { it.isNotBlank() }?.let { "$api/image/series-cover?seriesId=${dto.id}&apiKey=$it" },
                )
            }
        }
    }

    /** Takes a series off On Deck until it's next read */
    suspend fun removeFromOnDeck(seriesUrl: String) = withIOContext {
        val requestUrl = "${getApiFromUrl(seriesUrl)}/Series/remove-from-on-deck?seriesId=${getIdFromUrl(seriesUrl)}"
        authClient.newCall(POST(requestUrl, body = jsonBody("{}"))).awaitSuccess().close()
    }

    private fun jsonBody(body: String) = body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())

    companion object {
        /** The highest chapter number, or how many whole volumes there are if that's more. Specials aren't counted. */
        internal fun totalChapters(volumes: List<VolumeDto>): Long =
            countChapters(volumes).let { (highest, wholeVolumes) -> maxOf(highest, wholeVolumes) }

        /** Whether there are only whole volumes, and no chapters with a number. */
        internal fun isWholeVolumes(volumes: List<VolumeDto>): Boolean =
            countChapters(volumes).let { (highest, wholeVolumes) -> highest == 0L && wholeVolumes > 0 }

        /**
         * How far a series has been read, to show with [total]. Kavita gives the last volume read as a fraction, such as
         * 0.0003 for volume 3. That's only ever in a series with at least that many volumes, unlike chapter 0.5.
         */
        internal fun chaptersRead(lastRead: Float, total: Long): Int {
            val volumes = (lastRead * VOLUME_SCALE).roundToInt()
            return if (lastRead > 0f && lastRead < 1f && volumes <= total) volumes else lastRead.toInt()
        }

        /** The highest chapter number, and how many whole volumes there are. */
        private fun countChapters(volumes: List<VolumeDto>): Pair<Long, Long> {
            var wholeVolumes = 0L
            var highest = 0L
            for (volume in volumes) {
                val volumeNumber = volume.minNumber ?: volume.number.toFloat()
                if (volumeNumber >= SPECIAL_NUMBER) continue
                val number = volume.chapters.filter { it.isSpecial != true }
                    .mapNotNull { it.number?.replace(",", ".")?.toFloatOrNull() }
                    .maxOrNull() ?: continue
                when {
                    number > 0f -> highest = maxOf(highest, number.toLong())
                    // Whole volumes have chapter number -100000, or 0 on older servers
                    number == 0f || (number <= UNNUMBERED_NUMBER && volumeNumber > UNNUMBERED_NUMBER) -> wholeVolumes++
                }
            }
            return highest to wholeVolumes
        }

        internal fun readChapterIds(volumes: List<VolumeDto>): Set<Int> = volumes.flatMap { it.chapters }
            .filter { (it.pages ?: 0) > 0 && (it.pagesRead ?: 0) >= (it.pages ?: 0) }
            .mapNotNullTo(mutableSetOf()) { it.id }

        fun getApiFromUrl(url: String): String = url.substringBefore("/api/") + "/api"

        /** Kavita's ID for a chapter, from the URL the extension gives it */
        fun chapterId(chapterUrl: String): Int? =
            chapterUrl.substringAfter("/Chapter/").substringBefore("_").substringBefore("?").toIntOrNull()

        private const val SERIES_PAGE_SIZE = 30
        private const val READING_LIST_PAGE_SIZE = 100

        /** Kavita divides volume numbers by this where it takes or gives a chapter number. */
        private const val VOLUME_SCALE = 10_000

        /** How long the list of libraries is kept before it's fetched again. */
        private const val LIBRARIES_CACHE_TIME = 30 * 60 * 1000L

        /** Every series on the list, in its own order. 1 is Kavita's FilterCombination.And. */
        private const val EVERY_SERIES_FILTER = """{"statements":[],"combination":1,"limitTo":0}"""

        /** Kavita's MangaFormat for EPUB */
        internal const val EPUB_FORMAT = 3
        private const val UNNUMBERED_NUMBER = -100_000f
        private const val SPECIAL_NUMBER = 100_000f
    }
}
