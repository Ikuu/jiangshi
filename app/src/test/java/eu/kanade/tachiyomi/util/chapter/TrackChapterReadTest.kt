package eu.kanade.tachiyomi.util.chapter

import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.util.system.isOnline
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import yokai.domain.track.interactor.GetTrack
import yokai.domain.track.interactor.InsertTrack

class TrackChapterReadTest {
    private val server = service(eachChapter = true)
    private val website = service(eachChapter = false)
    private val serverTrack = Track.create(1L).apply { last_chapter_read = 14f }
    private val websiteTrack = Track.create(2L).apply { last_chapter_read = 14f }
    private val preferences = mockk<PreferencesHelper>(relaxed = true)
    private val insertTrack = mockk<InsertTrack>(relaxed = true)
    private val getTrack = mockk<GetTrack> {
        coEvery { awaitAllByMangaId(7L) } returns listOf(serverTrack, websiteTrack)
    }
    private val trackManager = mockk<TrackManager> {
        every { getService(1L) } returns server
        every { getService(2L) } returns website
    }

    private fun service(eachChapter: Boolean) = mockk<TrackService>(relaxed = true) {
        every { isLogged } returns true
        every { syncsEachChapter } returns eachChapter
        coEvery { update(any(), any()) } answers { firstArg() }
    }

    @BeforeEach
    fun setUp() {
        mockkStatic("eu.kanade.tachiyomi.util.system.ContextExtensionsKt")
        every { preferences.context.isOnline() } returns true
    }

    @AfterEach
    fun tearDown() = unmockkStatic("eu.kanade.tachiyomi.util.system.ContextExtensionsKt")

    private fun finishChapter17(incognito: Boolean) = runBlocking {
        every { preferences.incognitoMode().get() } returns incognito
        updateTrackChapterRead(preferences, 7L, 17f, true, getTrack, insertTrack, trackManager)
    }

    @Test
    fun `servers sent each chapter aren't also told to mark everything before it read`() {
        finishChapter17(incognito = false)
        coVerify(exactly = 0) { server.update(any(), any()) }
        coVerify(exactly = 1) { website.update(websiteTrack, true) }
        assertEquals(17f, serverTrack.last_chapter_read)
        coVerify { insertTrack.await(serverTrack) }
    }

    @Test
    fun `incognito mode updates nothing`() {
        finishChapter17(incognito = true)
        coVerify(exactly = 0) { website.update(any(), any()) }
        coVerify(exactly = 0) { insertTrack.await(any()) }
        assertEquals(14f, websiteTrack.last_chapter_read)
    }

    @Test
    fun `a linked series shows how far it's read without anything being sent`() = runBlocking {
        updateLinkedTrackPosition(7L, 17f, getTrack, insertTrack, trackManager)
        assertEquals(17f, serverTrack.last_chapter_read)
        assertEquals(14f, websiteTrack.last_chapter_read)
        coVerify(exactly = 1) { insertTrack.await(serverTrack) }
        coVerify(exactly = 0) { server.update(any(), any()) }
        coVerify(exactly = 0) { website.update(any(), any()) }
    }

    @Test
    fun `a linked series that's further on isn't moved back`() = runBlocking {
        updateLinkedTrackPosition(7L, 12f, getTrack, insertTrack, trackManager)
        assertEquals(14f, serverTrack.last_chapter_read)
        coVerify(exactly = 0) { insertTrack.await(any()) }
    }
}
