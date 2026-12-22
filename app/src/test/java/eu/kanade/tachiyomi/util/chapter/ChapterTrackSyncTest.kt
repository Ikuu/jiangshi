package eu.kanade.tachiyomi.util.chapter

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.data.track.EnhancedTrackService
import eu.kanade.tachiyomi.data.track.TrackService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import yokai.domain.chapter.interactor.UpdateChapter
import yokai.domain.chapter.models.ChapterUpdate
import yokai.domain.track.interactor.InsertTrack

class ChapterTrackSyncTest {
    private val sent = mutableListOf<Float>()
    private val written = mutableListOf<ChapterUpdate>()
    private val insertTrack = mockk<InsertTrack>(relaxed = true)
    private val updateChapter = mockk<UpdateChapter> {
        coEvery { awaitAll(any()) } answers { written.addAll(firstArg<List<ChapterUpdate>>()) }
    }
    private val service = mockk<TrackService>(moreInterfaces = arrayOf(EnhancedTrackService::class)) {
        every { syncsChaptersOnRefresh } returns true
        coEvery { confirmRead(any(), any<List<Chapter>>()) } answers { secondArg() }
        coEvery { update(any(), any()) } answers { firstArg<Track>().also { sent.add(it.last_chapter_read) } }
    }

    private fun chapter(number: Float, read: Boolean) = Chapter.create().apply {
        id = (number * 10).toLong() + 100
        url = "/$number"
        name = "Chapter $number"
        chapter_number = number
        this.read = read
    }

    private fun track(lastRead: Float) = Track.create(1L).apply { last_chapter_read = lastRead }

    private fun sync(chapters: List<Chapter>, track: Track) = runBlocking {
        syncChaptersWithTrackServiceTwoWay(chapters, track, service, updateChapter, insertTrack)
    }

    private fun List<Chapter>.readNumbers() = filter { it.read }.map { it.chapter_number }

    @Test
    fun `chapters after a gap aren't sent as read up to`() {
        val chapters = (1..10).map { chapter(it.toFloat(), read = it <= 5 || it == 8) }
        sync(chapters, track(3f))
        assertEquals(listOf(5f), sent)
    }

    @Test
    fun `a tracker further ahead marks only the chapters missing here`() {
        val chapters = (1..5).map { chapter(it.toFloat(), read = it <= 2) }
        val newlyRead = sync(chapters, track(4f))
        assertEquals(listOf(3f, 4f), newlyRead.map { it.chapter_number })
        assertEquals(newlyRead.map { it.id }, written.map { it.id })
        assertEquals(emptyList<Float>(), sent)
    }

    @Test
    fun `the tracker is never moved back`() {
        val track = track(5f)
        sync(listOf(chapter(6f, read = false), chapter(7f, read = false)), track)
        assertEquals(emptyList<Float>(), sent)
        assertEquals(5f, track.last_chapter_read)
    }

    @Test
    fun `nothing is written or sent when both already match`() {
        sync((1..5).map { chapter(it.toFloat(), read = it <= 3) }, track(3f))
        assertEquals(emptyList<ChapterUpdate>(), written)
        assertEquals(emptyList<Float>(), sent)
        coVerify(exactly = 0) { insertTrack.await(any()) }
    }

    @Test
    fun `chapters without a number are left alone and don't hide the ones read after them`() {
        val chapters = listOf(chapter(-1f, read = false), chapter(1f, read = true), chapter(2f, read = false))
        sync(chapters, track(0f))
        assertEquals(listOf(1f), chapters.readNumbers())
        assertEquals(listOf(1f), sent)
    }

    @Test
    fun `trackers that sync chapters one by one are left out`() {
        every { service.syncsChaptersOnRefresh } returns false
        val chapters = (1..10).map { chapter(it.toFloat(), read = it == 1) }
        assertEquals(emptyList<Chapter>(), sync(chapters, track(9f)))
        assertEquals(listOf(1f), chapters.readNumbers())
        assertEquals(emptyList<Float>(), sent)
    }

    @Test
    fun `chapters the tracker says weren't read are left unread`() {
        coEvery { service.confirmRead(any(), any<List<Chapter>>()) } answers {
            secondArg<List<Chapter>>().filter { it.chapter_number == 2f }
        }
        val chapters = (1..5).map { chapter(it.toFloat(), read = it == 1) }
        assertEquals(listOf(2f), sync(chapters, track(4f)).map { it.chapter_number })
        assertEquals(listOf(1f, 2f), chapters.readNumbers())
        assertEquals(emptyList<Float>(), sent)
    }

    @Test
    fun `nothing is marked read when the tracker can't be asked`() {
        coEvery { service.confirmRead(any(), any<List<Chapter>>()) } throws IOException("offline")
        val chapters = (1..5).map { chapter(it.toFloat(), read = it == 1) }
        assertEquals(emptyList<Chapter>(), sync(chapters, track(4f)))
        assertEquals(listOf(1f), chapters.readNumbers())
    }

    @Test
    fun `a failed update still reports the chapters marked read and doesn't save the position`() {
        coEvery { service.update(any(), any()) } throws IOException("offline")
        val chapters = listOf(chapter(1f, read = false), chapter(2f, read = true))
        assertEquals(listOf(1f), sync(chapters, track(1f)).map { it.chapter_number })
        coVerify(exactly = 0) { insertTrack.await(any()) }
    }
}
