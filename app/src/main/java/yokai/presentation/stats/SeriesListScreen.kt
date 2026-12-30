package yokai.presentation.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.util.compose.LocalRouter
import eu.kanade.tachiyomi.util.compose.currentOrThrow
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import java.io.Serializable
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import uy.kohesive.injekt.injectLazy
import yokai.domain.manga.interactor.GetLibraryManga
import yokai.domain.manga.interactor.GetManga
import yokai.domain.stats.GenreStats
import yokai.domain.stats.ReadingStats
import yokai.domain.stats.SeriesStats
import yokai.domain.stats.StatsPeriod
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.i18n.MR
import yokai.presentation.manga.components.MangaCover
import yokai.presentation.manga.components.MangaCoverRatio
import yokai.presentation.reading.CardListScreen
import yokai.presentation.stats.StatsScreenModel.SeriesKey
import yokai.util.Screen

/** The series behind a figure on Statistics. Serializable to go in a screen's state. */
sealed interface SeriesListFilter : Serializable {
    /** Series of a genre read in a period. */
    data class Genre(val name: String, val period: StatsPeriod) : SeriesListFilter

    /** Series in the library with a publishing status. */
    data class Status(val status: Int) : SeriesListFilter

    /** Series in the library from a source. */
    data class Source(val id: Long) : SeriesListFilter
}

/** Lists the series behind a genre, status or source tapped on Statistics. */
class SeriesListScreen(private val filter: SeriesListFilter) : Screen() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val router = LocalRouter.current
        val navigator = LocalNavigator.currentOrThrow
        val screenModel = rememberScreenModel { SeriesListScreenModel(filter) }
        val state by screenModel.state.collectAsState()
        val time = remember(context) { { ms: Long -> context.formatReadTime(ms) } }
        val openManga: (Manga) -> Unit = { router?.pushController(MangaDetailsController(it).withFadeTransaction()) }

        LaunchedEffect(Unit) { screenModel.refresh() }

        CardListScreen(
            title = when (filter) {
                is SeriesListFilter.Genre -> filter.name
                is SeriesListFilter.Status -> stringResource(statusName(filter.status))
                is SeriesListFilter.Source -> screenModel.sourceName(filter.id)
            },
            loading = state == SeriesListScreenModel.State.Loading,
            onBack = { navigator.pop() },
            bottomPadding = LocalStatsTab.current?.bottomPadding ?: 0.dp,
        ) {
            when (val current = state) {
                SeriesListScreenModel.State.Loading -> Unit
                is SeriesListScreenModel.State.Read -> {
                    val maxTime = current.series.firstOrNull()?.first?.time?.takeIf { it > 0 } ?: 1L
                    items(current.series, key = { (series, _) -> "${series.mangaSource} ${series.mangaUrl}" }) { (series, manga) ->
                        SeriesRow(
                            rank = null,
                            series = series,
                            entries = null,
                            manga = manga,
                            fraction = series.time.toFloat() / maxTime,
                            time = time,
                            onClick = openManga,
                        )
                    }
                }
                is SeriesListScreenModel.State.Library -> items(current.series, key = { it.manga.id!! }) { LibraryRow(it, openManga) }
            }
        }
    }
}

@Composable
private fun LibraryRow(item: LibraryManga, openManga: (Manga) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { openManga(item.manga) },
    ) {
        MangaCover(data = item.manga, ratio = MangaCoverRatio.BOOK, shape = RoundedCornerShape(6.dp), modifier = Modifier.width(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.manga.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(MR.strings.shelf_progress, item.read, item.unread),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Meter(item.read.toFloat() / item.totalChapters.coerceAtLeast(1))
        }
    }
}

class SeriesListScreenModel(private val filter: SeriesListFilter) : StateScreenModel<SeriesListScreenModel.State>(State.Loading) {

    private val getReadingSessions: GetReadingSessions by injectLazy()
    private val getManga: GetManga by injectLazy()
    private val getLibraryManga: GetLibraryManga by injectLazy()
    private val sourceManager: SourceManager by injectLazy()

    private var loadJob: Job? = null

    fun sourceName(id: Long): String = sourceManager.getOrStub(id).name

    fun refresh() {
        loadJob?.cancel()
        loadJob = screenModelScope.launchIO {
            mutableState.value = when (filter) {
                is SeriesListFilter.Genre -> read(filter)
                is SeriesListFilter.Status -> library { it.manga.status == filter.status }
                is SeriesListFilter.Source -> library { it.manga.source == filter.id }
            }
        }
    }

    private suspend fun read(filter: SeriesListFilter.Genre): State.Read {
        val stats = ReadingStats.calculate(getReadingSessions.awaitAll(), filter.period, Instant.now(), ZoneId.systemDefault())
        val keys = stats.series.map { it.key }.toSet()
        val manga = getManga.awaitAll().associateBy { SeriesKey(it.source, it.url) }.filterKeys { it in keys }
        return State.Read(
            stats.series.mapNotNull { series ->
                manga[series.key]
                    ?.takeIf { found -> GenreStats.names(found.genre).any { it.equals(filter.name, ignoreCase = true) } }
                    ?.let { series to it }
            },
        )
    }

    private suspend fun library(matches: (LibraryManga) -> Boolean): State.Library = State.Library(
        getLibraryManga.await().distinctBy { it.manga.id }.filter(matches).sortedBy { it.manga.title.lowercase() },
    )

    sealed interface State {
        @Immutable
        data object Loading : State

        /** Series read, most read first. */
        @Immutable
        data class Read(val series: List<Pair<SeriesStats, Manga>>) : State

        /** Series in the library, by title. */
        @Immutable
        data class Library(val series: List<LibraryManga>) : State
    }
}
