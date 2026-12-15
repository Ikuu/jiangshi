package eu.kanade.tachiyomi.data.track.suwayomi

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ServerChapterSelectionTest {
    private val chapters = Json.decodeFromString<MangaChaptersData>(
        """
        {"manga":{"chapters":{"nodes":[
            {"id":1,"chapterNumber":12,"pageCount":20,"user":{"isDownloaded":true}},
            {"id":2,"chapterNumber":12,"pageCount":30},
            {"id":3,"chapterNumber":13,"pageCount":15,"isRead":true}
        ]}}}
        """.trimIndent(),
    ).manga.chapters.nodes

    @Test
    fun `ambiguous selection blocks the entire removal before deleting or dequeueing`() {
        assertNull(uniqueRemovalTargets(chapters, setOf(12f)))
        assertNull(uniqueRemovalTargets(chapters, setOf(12f, 13f)))
    }

    @Test
    fun `unselected duplicates do not prevent an unambiguous removal`() {
        assertEquals(listOf(chapters.last()), uniqueRemovalTargets(chapters, setOf(13f)))
        assertEquals(emptyList<ChapterNode>(), uniqueRemovalTargets(chapters, setOf(14f)))
    }

    @Test
    fun `missing numbers stay pending while matches include unchanged chapters`() = runBlocking {
        val sent = mutableListOf<Int>()
        val matched = applyChapterMarks(chapters, setOf(12f, 13f, 14f), { !it.isRead }) { sent.addAll(it) }
        assertEquals(listOf(1, 2), sent)
        assertEquals(setOf(12f, 13f), matched)
    }

    @Test
    fun `an empty server list cannot acknowledge any pending changes`() = runBlocking {
        val matched = applyChapterMarks(emptyList(), setOf(12f), { true }) { error("unexpected mutation") }
        assertEquals(emptySet<Float>(), matched)
    }
}
