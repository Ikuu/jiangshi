package eu.kanade.tachiyomi.data.track.suwayomi

import eu.kanade.tachiyomi.core.preference.Preference
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.SourceManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.spyk
import io.mockk.unmockkObject
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import yokai.domain.manga.interactor.GetManga
import yokai.domain.track.interactor.GetTrack

class SuwayomiServerTrackersTest {
    private val stored = mutableMapOf<String, Set<String>>()
    private val manga = mockk<Manga>(relaxed = true) {
        every { id } returns 7L
        every { url } returns "/manga/1"
    }
    private val api = mockk<TachideskApi>(relaxed = true)
    private val preferences = mockk<PreferencesHelper>(relaxed = true) {
        every { trackingsToAddOnline() } returns set("trackers")
        every { suwayomiPendingMarks() } returns set("marks")
        every { suwayomiPendingBookmarks() } returns set("bookmarks")
        every { updatePendingTracks(any()) } answers {
            firstArg<(Set<String>) -> Set<String>>()(stored["trackers"].orEmpty()).also { stored["trackers"] = it }
        }
    }
    private lateinit var suwayomi: Suwayomi

    private fun set(key: String) = mockk<Preference<Set<String>>> {
        every { get() } answers { stored[key].orEmpty() }
        every { set(any()) } answers { stored[key] = firstArg() }
    }

    @BeforeEach
    fun setUp() {
        startKoin {
            modules(
                module {
                    single { preferences }
                    single { mockk<SourceManager>(relaxed = true) }
                    single { mockk<GetTrack> { coEvery { awaitAllByMangaId(any()) } returns emptyList() } }
                    single { mockk<GetManga> { coEvery { awaitById(7L) } returns manga } }
                },
            )
        }
        mockkObject(DelayedTrackingUpdateJob.Companion)
        every { DelayedTrackingUpdateJob.setupTask(any()) } just runs
        suwayomi = spyk(Suwayomi(mockk(relaxed = true), 9L))
        every { suwayomi.api } returns api
        every { suwayomi.accept(any()) } returns true
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(DelayedTrackingUpdateJob.Companion)
        stopKoin()
    }

    @Test
    fun `a chapter finished offline updates the server's trackers once its mark is through`() = runBlocking {
        coEvery { api.setChaptersRead(any(), any(), any(), any()) } throws IOException("offline")
        suwayomi.updateChaptersRead(manga, listOf(17f), true, updateServerTrackers = true)
        assertEquals(setOf("7:9:17.0"), stored["trackers"])

        suwayomi.sendAllPendingMarks()
        coVerify(exactly = 0) { api.updateServerTrackers(any()) }

        coEvery { api.setChaptersRead(any(), any(), any(), any()) } answers { secondArg() }
        suwayomi.sendAllPendingMarks()
        coVerifyOrder {
            api.setChaptersRead(any(), setOf(17f), true, false)
            api.updateServerTrackers(any())
        }
        assertEquals(emptySet<String>(), stored["trackers"])
        assertEquals(emptySet<String>(), stored["marks"])
    }

    @Test
    fun `nothing is queued for the server's trackers when they aren't to be updated`() = runBlocking {
        coEvery { api.setChaptersRead(any(), any(), any(), any()) } throws IOException("offline")
        suwayomi.updateChaptersRead(manga, listOf(17f), true, updateServerTrackers = false)
        assertEquals(emptySet<String>(), stored["trackers"].orEmpty())
    }
}
