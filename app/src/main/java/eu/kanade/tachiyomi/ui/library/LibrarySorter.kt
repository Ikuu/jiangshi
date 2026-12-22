package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.data.database.models.Category
import eu.kanade.tachiyomi.util.lang.removeArticles
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import uy.kohesive.injekt.api.get

/** Puts the library's categories in order, and the series in each by the category's own sorting. */
class LibrarySorter(
    private val allCategories: List<Category>,
    private val removeArticles: Boolean,
    private val randomSeed: () -> Int,
) {
    fun sort(library: LibraryMap): LibraryMap {
        // Making sure `allCategories` is stable for `.sort()`
        val categoryOrderMap = allCategories.associate { it.id to it.order }

        val sortFn: (LibraryItem, LibraryItem) -> Int = { i1, i2 ->
            val category = i1.header.category
            val compare = when {
                i1 is LibraryPlaceholderItem -> -1
                i2 is LibraryPlaceholderItem -> 1
                i1 !is LibraryMangaItem || i2 !is LibraryMangaItem -> 0
                category.mangaSort != null -> {
                    var sort = when (category.sortingMode() ?: LibrarySort.Title) {
                        LibrarySort.Title -> sortAlphabetical(i1, i2)
                        LibrarySort.LatestChapter -> i2.manga.latestUpdate.compareTo(i1.manga.latestUpdate)
                        LibrarySort.Unread -> when {
                            i1.manga.unread == i2.manga.unread -> 0
                            i1.manga.unread == 0 -> if (category.isAscending()) 1 else -1
                            i2.manga.unread == 0 -> if (category.isAscending()) -1 else 1
                            else -> i1.manga.unread.compareTo(i2.manga.unread)
                        }
                        LibrarySort.LastRead -> {
                            i2.manga.lastRead.compareTo(i1.manga.lastRead)
                        }
                        LibrarySort.TotalChapters -> {
                            i2.manga.totalChapters.compareTo(i1.manga.totalChapters)
                        }
                        LibrarySort.DateFetched -> {
                            i2.manga.lastFetch.compareTo(i1.manga.lastFetch)
                        }
                        LibrarySort.DateAdded -> i2.manga.manga.date_added.compareTo(i1.manga.manga.date_added)
                        LibrarySort.DragAndDrop -> {
                            if (category.isDynamic) {
                                val category1 = categoryOrderMap[i1.manga.category] ?: 0
                                val category2 = categoryOrderMap[i2.manga.category] ?: 0
                                category1.compareTo(category2)
                            } else {
                                sortAlphabetical(i1, i2)
                            }
                        }
                        LibrarySort.Random -> {
                            error("You're not supposed to be here...")
                        }
                    }
                    if (!category.isAscending()) sort *= -1
                    sort
                }
                category.mangaOrder.isNotEmpty() -> {
                    val order = category.mangaOrder
                    val index1 = order.indexOf(i1.manga.manga.id!!)
                    val index2 = order.indexOf(i2.manga.manga.id!!)
                    when {
                        index1 == index2 -> 0
                        index1 == -1 -> -1
                        index2 == -1 -> 1
                        else -> index1.compareTo(index2)
                    }
                }
                else -> 0
            }
            if (compare == 0 && i1 is LibraryMangaItem && i2 is LibraryMangaItem) {
                sortAlphabetical(i1, i2)
            } else {
                compare
            }
        }

        return library.mapValues { (category, values) ->
            if (LibrarySort.valueOf(category.mangaSort) == LibrarySort.Random) {
                return@mapValues values
                    .asSequence()
                    .shuffled(Random(randomSeed()))
                    .sortedWith { i1, i2 ->
                        when {
                            i1 is LibraryPlaceholderItem -> -1
                            i2 is LibraryPlaceholderItem -> 1
                            else -> 0
                        }
                    }
                    .toList()
            }

            values.sortedWith(Comparator(sortFn))
        }.toSortedMap { category, category2 ->
            when {
                // Force default category to always be at the top. This also for some reason fixed a bug where Default
                // category would disappear whenever a new category is added.
                category.id == 0 -> -1
                category2.id == 0 -> 1
                else -> category.order.compareTo(category2.order)
            }
        }
    }

    /**
     * Sort 2 manga by the their title (and remove articles if need be)
     *
     * @param i1 the first manga
     * @param i2 the second manga to compare
     */
    private fun sortAlphabetical(i1: LibraryMangaItem, i2: LibraryMangaItem): Int {
        return if (removeArticles) {
            i1.manga.manga.title.removeArticles().compareTo(i2.manga.manga.title.removeArticles(), true)
        } else {
            i1.manga.manga.title.compareTo(i2.manga.manga.title, true)
        }
    }
}
