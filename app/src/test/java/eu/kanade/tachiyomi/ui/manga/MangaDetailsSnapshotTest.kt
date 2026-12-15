package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.create
import eu.kanade.tachiyomi.domain.manga.models.Manga
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class MangaDetailsSnapshotTest {
    private val series = Manga.create("/series", "Series", 1L)

    @Test
    fun `restored ID loads the series before filters and tracking`() = runBlocking {
        val calls = mutableListOf<String>()
        val snapshot = MangaDetailsSnapshot.load(
            existing = null,
            findSeries = { calls.add("series"); series },
            exclusions = { calls.add("filters"); setOf("excluded") },
            tracks = { calls.add("tracks"); emptyList() },
        )
        assertEquals(listOf("series", "filters", "tracks"), calls)
        assertSame(series, snapshot?.series)
        assertEquals(setOf("excluded"), snapshot?.exclusions)
    }

    @Test
    fun `a deleted series stops startup before loading dependent state`() = runBlocking {
        assertNull(MangaDetailsSnapshot.load(null, { null }, { error("filters") }, { error("tracks") }))
    }

    @Test
    fun `opening a populated series skips the lookup`() = runBlocking {
        val snapshot = MangaDetailsSnapshot.load(series, { error("lookup") }, { emptySet() }, { emptyList() })
        assertSame(series, snapshot?.series)
    }
}
