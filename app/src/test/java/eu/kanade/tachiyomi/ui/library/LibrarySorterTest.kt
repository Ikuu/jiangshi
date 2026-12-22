package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.data.database.models.Category
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LibrarySorterTest {
    private fun category(id: Int, order: Int, sort: LibrarySort? = null, ascending: Boolean = true, manual: List<Long> = emptyList()) =
        mockk<Category> {
            every { this@mockk.id } returns id
            every { this@mockk.order } returns order
            every { isDynamic } returns false
            every { mangaSort } returns sort?.let { if (ascending) it.categoryValue else it.categoryValueDescending }
            every { sortingMode() } returns sort
            every { isAscending() } returns ascending
            every { mangaOrder } returns manual
        }

    private fun item(category: Category, id: Long, title: String, unread: Int = 0) = mockk<LibraryMangaItem> {
        val series = mockk<LibraryManga>(relaxed = true) {
            every { manga.id } returns id
            every { manga.title } returns title
            every { this@mockk.unread } returns unread
        }
        every { header.category } returns category
        every { manga } returns series
    }

    private fun sort(category: Category, vararg items: LibraryMangaItem, removeArticles: Boolean = false) =
        LibrarySorter(listOf(category), removeArticles) { 7 }.sort(mapOf(category to items.toList()))
            .getValue(category).map { (it as LibraryMangaItem).manga.manga.title }

    @Test
    fun `titles sort either way, with or without articles`() {
        val up = category(1, 0, LibrarySort.Title)
        assertEquals(listOf("Apple", "Berry", "The Aardvark"), sort(up, item(up, 1, "The Aardvark"), item(up, 2, "Berry"), item(up, 3, "Apple")))
        assertEquals(
            listOf("The Aardvark", "Apple", "Berry"),
            sort(up, item(up, 1, "The Aardvark"), item(up, 2, "Berry"), item(up, 3, "Apple"), removeArticles = true),
        )
        val down = category(1, 0, LibrarySort.Title, ascending = false)
        assertEquals(listOf("Berry", "Apple"), sort(down, item(down, 1, "Apple"), item(down, 2, "Berry")))
    }

    @Test
    fun `series with nothing unread go last whichever way it's sorted`() {
        for (ascending in listOf(true, false)) {
            val c = category(1, 0, LibrarySort.Unread, ascending)
            assertEquals("Done", sort(c, item(c, 1, "Done"), item(c, 2, "Few", 2), item(c, 3, "Many", 9)).last())
        }
    }

    @Test
    fun `an order set by hand is kept, with new series first`() {
        val c = category(1, 0, manual = listOf(3, 1))
        assertEquals(listOf("New", "C", "A"), sort(c, item(c, 1, "A"), item(c, 2, "New"), item(c, 3, "C")))
    }

    @Test
    fun `the default category comes first, then the rest in order`() {
        val library = listOf(category(5, 2, LibrarySort.Title), category(6, 1, LibrarySort.Title), category(0, 9, LibrarySort.Title))
        val sorted = LibrarySorter(library, false) { 7 }.sort(library.associateWith { emptyList() })
        assertEquals(listOf(0, 6, 5), sorted.keys.map { it.id })
    }
}
