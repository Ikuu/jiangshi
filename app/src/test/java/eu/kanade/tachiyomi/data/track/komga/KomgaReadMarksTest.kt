package eu.kanade.tachiyomi.data.track.komga

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.data.track.SyncRecords
import eu.kanade.tachiyomi.data.track.TestSyncRecords
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.SourceManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.spyk
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import yokai.domain.manga.interactor.GetManga
import yokai.domain.track.interactor.GetTrack

class KomgaReadMarksTest {
    private val test = TestSyncRecords()
    private val requests = mutableListOf<String>()
    private var status: (String) -> Int = { 204 }
    private var tracks = listOf(Track.create(TrackManager.KOMGA))
    private val manga = mockk<Manga>(relaxed = true) {
        every { id } returns 7L
        every { url } returns "http://home:25600/api/v1/series/S1"
    }
    private lateinit var komga: Komga

    private fun books(vararg ids: String) = ids.map { id ->
        Chapter.create().apply { url = "http://home:25600/api/v1/books/$id" }
    }

    @BeforeEach
    fun setUp() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            requests += "${request.method} $path ${request.body?.let { Buffer().apply(it::writeTo).readUtf8() }.orEmpty()}".trim()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status(path)).message("").body("".toResponseBody()).build()
        }.build()
        startKoin {
            modules(
                module {
                    single { test.records }
                    single { mockk<NetworkHelper> { every { this@mockk.client } returns client } }
                    single { mockk<SourceManager>(relaxed = true) }
                    single { mockk<GetTrack> { coEvery { awaitAllByMangaId(any()) } answers { tracks } } }
                    single { mockk<GetManga> { coEvery { awaitById(7L) } returns manga } }
                },
            )
        }
        mockkObject(DelayedTrackingUpdateJob.Companion)
        every { DelayedTrackingUpdateJob.setupTask(any()) } just runs
        komga = spyk(Komga(mockk(relaxed = true), TrackManager.KOMGA))
        every { komga.isLogged } returns true
        every { komga.accept(any()) } returns true
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(DelayedTrackingUpdateJob.Companion)
        stopKoin()
        test.close()
    }

    @Test
    fun `only the chapters marked are sent`() = runBlocking {
        komga.updateChaptersRead(manga, books("B17"), true)
        komga.updateChaptersRead(manga, books("B3"), false)
        assertEquals(
            listOf("""PATCH /api/v1/books/B17/read-progress {"completed":true}""", "DELETE /api/v1/books/B3/read-progress"),
            requests,
        )
        assertEquals(0, test.records.pendingCount())
    }

    @Test
    fun `one that fails is kept and sent later, without repeating ones that got through`() = runBlocking {
        status = { if ("B2" in it) 500 else 204 }
        komga.updateChaptersRead(manga, books("B1", "B2"), true)
        assertEquals(listOf(SyncRecords.Mark(7, "B2", true)), komga.allPendingMarks())
        verify { DelayedTrackingUpdateJob.setupTask(any()) }
        assertEquals(listOf("B1"), komga.confirmRead(tracks.single().apply { manga_id = 7 }, books("B1", "B2")).map { KomgaApi.bookId(it.url) })

        requests.clear()
        status = { 204 }
        komga.sendAllPendingMarks()
        assertEquals(listOf("""PATCH /api/v1/books/B2/read-progress {"completed":true}"""), requests)
        assertEquals(0, test.records.pendingCount())
    }

    @Test
    fun `a book that's gone from the server isn't tried again`() = runBlocking {
        status = { 404 }
        komga.updateChaptersRead(manga, books("B1"), true)
        assertEquals(0, test.records.pendingCount())
    }

    @Test
    fun `series that aren't tracked with Komga are left alone`() = runBlocking {
        tracks = emptyList()
        komga.updateChaptersRead(manga, books("B1"), true)
        assertEquals(emptyList<String>(), requests)
        assertEquals(0, test.records.pendingCount())
    }

    @Test
    fun `book IDs come from the extension's chapter URLs`() {
        assertEquals("0ABC", KomgaApi.bookId("http://home/api/v1/books/0ABC"))
        assertEquals("0ABC", KomgaApi.bookId("http://home/api/v1/books/0ABC/pages?x=1"))
        assertNull(KomgaApi.bookId("http://home/chapter/3"))
    }
}
