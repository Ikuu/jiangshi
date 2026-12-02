package eu.kanade.tachiyomi.data.track.kavita

import eu.kanade.tachiyomi.data.database.models.Chapter
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KavitaRelatedSeriesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun series(id: Int, name: String) =
        """{"id":$id,"name":"$name","pages":100,"pagesRead":0,"format":1,"libraryId":1,"summary":"Left out"}"""

    @Test
    fun `related series are read from Kavita's response, prequels and sequels first`() {
        val body = """
            {"sourceSeriesId":1,"sequels":[${series(3, "Part 3")}],"prequels":[${series(2, "Part 1")}],
             "spinOffs":[${series(4, "Side")}],"adaptations":[],"sideStories":[],"characters":[],"contains":[],
             "others":[],"alternativeSettings":[],"alternativeVersions":[],"doujinshis":[],"parent":[],
             "editions":[],"annuals":[]}
        """.trimIndent()
        val related = json.decodeFromString<RelatedSeriesDto>(body).byKind()
            .flatMap { (relation, series) -> series.map { relation to it.name } }
        assertEquals(
            listOf(KavitaRelation.Prequel to "Part 1", KavitaRelation.Sequel to "Part 3", KavitaRelation.SpinOff to "Side"),
            related,
        )
    }

    @Test
    fun `a relation the server leaves out is empty`() {
        assertTrue(json.decodeFromString<RelatedSeriesDto>("""{"sourceSeriesId":1}""").byKind().all { it.second.isEmpty() })
    }

    @Test
    fun `a related series counts as read once every page is`() {
        fun related(pages: Int, pagesRead: Int) = KavitaRelatedSeries.Related(KavitaRelation.Sequel, "", "", pages, pagesRead)
        assertTrue(related(100, 100).isRead)
        assertFalse(related(100, 40).isRead)
        assertTrue(related(100, 40).isStarted)
        assertFalse(related(0, 0).isRead)
        assertFalse(related(100, 0).isStarted)
    }

    private fun chapter(id: Int, read: Boolean = false, lastPageRead: Int = 0) = Chapter.create().apply {
        url = "/Chapter/$id"
        this.read = read
        last_page_read = lastPageRead
    }

    private fun info(pages: Int, pagesRead: Int) =
        KavitaChapterInfo(volume = null, number = 1f, pages = pages, pagesRead = pagesRead, type = KavitaEntryType.Chapter)

    @Test
    fun `progress on the server is brought in, only moving forward`() {
        val layout = KavitaSeriesLayout(
            libraryType = null,
            isComic = false,
            chapters = mapOf(1 to info(20, 20), 2 to info(20, 5), 3 to info(20, 5), 4 to info(20, 0), 5 to info(20, 20)),
        )
        val finished = chapter(1)
        val partly = chapter(2)
        val furtherInApp = chapter(3, lastPageRead = 10)
        val unread = chapter(4)
        val waiting = chapter(5)
        val changed = layout.applyProgress(listOf(finished, partly, furtherInApp, unread, waiting), waiting = setOf(5))

        assertEquals(listOf(finished, partly), changed)
        assertTrue(finished.read)
        assertEquals(5, partly.last_page_read)
        assertEquals(15, partly.pages_left)
        assertEquals(10, furtherInApp.last_page_read)
        assertFalse(waiting.read)
    }
}
