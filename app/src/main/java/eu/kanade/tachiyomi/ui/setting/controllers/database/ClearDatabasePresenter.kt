package eu.kanade.tachiyomi.ui.setting.controllers.database

import eu.kanade.tachiyomi.data.database.models.SourceIdMangaCount
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.ui.base.presenter.BaseCoroutinePresenter
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.withUIContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.data.DatabaseHandler

class ClearDatabasePresenter : BaseCoroutinePresenter<ClearDatabaseController>() {

    private val handler = Injekt.get<DatabaseHandler>()

    private val sourceManager = Injekt.get<SourceManager>()

    var sortBy = SortSources.ALPHA
        private set

    var hasStubSources = false

    enum class SortSources {
        ALPHA,
        MOST_ENTRIES,
    }

    override fun onCreate() {
        super.onCreate()
        presenterScope.launchUI {
            getDatabaseSources()
        }
    }

    fun clearDatabaseForSourceIds(sources: List<Long>, keepReadManga: Boolean) {
        presenterScope.launchIO {
            // Series linked across Kavita and Suwayomi are kept, as a link needs both in the database
            val trackManager = Injekt.get<TrackManager>()
            val linked = trackManager.linkedSeries.linkedIds()
            // Finishes even if the screen is closed, so nothing's left behind for the series just deleted
            withContext(NonCancellable) {
                handler.await(true) {
                    if (keepReadManga) {
                        mangasQueries.deleteNotInLibraryAndNotReadBySourceIds(sources, linked)
                    } else {
                        mangasQueries.deleteNotInLibraryBySourceIds(sources, linked)
                    }
                    historyQueries.deleteAllUnread()
                }
                val remaining = handler.awaitList { mangasQueries.findAllIds() }.toSet()
                trackManager.forgetMissingSeries { it in remaining }
            }
            getDatabaseSources()
        }
    }

    fun reorder(sortBy: SortSources) {
        this.sortBy = sortBy
        presenterScope.launchUI {
            getDatabaseSources()
        }
    }

    private suspend fun getDatabaseSources() = withUIContext {
        hasStubSources = false
        val sources = handler.awaitList {
            mangasQueries.getSourceIdsOfNotInLibrary { source, count -> SourceIdMangaCount(source, count) }
        }
            .map {
                val sourceObj = sourceManager.getOrStub(it.source)
                hasStubSources = sourceObj is SourceManager.StubSource || hasStubSources
                ClearDatabaseSourceItem(sourceObj, it.count)
            }
            .sortedWith(
                compareBy(
                    {
                        when (sortBy) {
                            SortSources.ALPHA -> it.source.name
                            SortSources.MOST_ENTRIES -> Int.MAX_VALUE - it.mangaCount
                        }
                    },
                    { it.source.name },
                ),
            )
        view?.setItems(sources)
    }
}
