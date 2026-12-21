package eu.kanade.tachiyomi.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import uy.kohesive.injekt.injectLazy
import yokai.domain.library.SmartShelf
import yokai.domain.manga.interactor.GetLibraryManga
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold
import yokai.presentation.manga.components.MangaCover
import yokai.presentation.manga.components.MangaCoverRatio
import yokai.presentation.stats.Meter

class SmartShelvesController : BaseComposeController() {
    private val library: GetLibraryManga by injectLazy()

    @Composable
    override fun ScreenContent() {
        var selected by rememberSaveable { mutableStateOf(SmartShelf.NEARLY_FINISHED) }
        val shelves by remember {
            library.subscribe().map { rows ->
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val series = rows.distinctBy { it.manga.id }.sortedBy { it.manga.title }
                SmartShelf.entries.associateWith { it.select(series, today, zone) }
            }.flowOn(Dispatchers.Default)
        }.collectAsState(initial = null)
        YokaiScaffold(
            title = stringResource(MR.strings.smart_shelves),
            onNavigationIconClicked = { router.handleBack() },
            appBarType = AppBarType.SMALL,
        ) { padding ->
            Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SmartShelf.entries) { shelf ->
                        val count = shelves?.get(shelf)?.size
                        FilterChip(
                            selected = selected == shelf,
                            onClick = { selected = shelf },
                            label = { Text(stringResource(shelf.label) + (count?.let { " · $it" } ?: "")) },
                        )
                    }
                }
                Text(
                    stringResource(selected.hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                val matches = shelves?.get(selected)
                when {
                    matches == null -> CircularProgressIndicator()
                    matches.isEmpty() -> Text(stringResource(MR.strings.empty_shelf))
                    else -> androidx.compose.runtime.key(selected) {
                        LazyColumn {
                            items(matches, key = { it.manga.id!! }) { item ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        router.pushController(MangaDetailsController(item.manga).withFadeTransaction())
                                    }.padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MangaCover(
                                        data = item.manga,
                                        ratio = MangaCoverRatio.BOOK,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.width(54.dp),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(item.manga.title, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            stringResource(MR.strings.shelf_progress, item.read, item.unread),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Meter(item.read.toFloat() / item.totalChapters.coerceAtLeast(1))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val SmartShelf.label get() = when (this) {
    SmartShelf.NEARLY_FINISHED -> MR.strings.shelf_nearly
    SmartShelf.PAUSED -> MR.strings.shelf_paused
    SmartShelf.BINGE -> MR.strings.shelf_binge
    SmartShelf.SIX_MONTHS -> MR.strings.shelf_return
}

private val SmartShelf.hint get() = when (this) {
    SmartShelf.NEARLY_FINISHED -> MR.strings.shelf_nearly_hint
    SmartShelf.PAUSED -> MR.strings.shelf_paused_hint
    SmartShelf.BINGE -> MR.strings.shelf_binge_hint
    SmartShelf.SIX_MONTHS -> MR.strings.shelf_return_hint
}
