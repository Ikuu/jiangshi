package eu.kanade.tachiyomi.ui.manga

import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.UnifiedSeries
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.injectLazy
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold

class UnifiedSeriesController(bundle: Bundle) : BaseComposeController(bundle) {
    constructor(id: Long) : this(Bundle().apply { putLong("series", id) })

    private val tracks: TrackManager by injectLazy()

    @Composable
    override fun ScreenContent() {
        val id = args.getLong("series")
        val context = LocalContext.current
        val series by remember(id) {
            tracks.linkedSeries.unified(id).flowOn(Dispatchers.IO)
        }.collectAsState(initial = null)
        LaunchedEffect(id) { withContext(Dispatchers.IO) { tracks.linkedSeries.refreshPartner(id) } }
        fun open(edition: UnifiedSeries.Edition) {
            startActivity(ReaderActivity.newIntent(context, edition.manga, edition.chapter, unified = true))
        }
        YokaiScaffold(
            title = stringResource(MR.strings.unified_series),
            onNavigationIconClicked = { router.handleBack() },
            appBarType = AppBarType.SMALL,
        ) { padding ->
            val list = series
            LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                val first = list?.numbered?.firstOrNull() ?: list?.extras?.firstOrNull()
                if (list == null || first == null) {
                    item { Text(stringResource(if (series == null) MR.strings.loading else MR.strings.unified_empty)) }
                    return@LazyColumn
                }
                item {
                    Text(first.preferred.manga.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(MR.strings.unified_hint),
                        modifier = Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    list.next?.preferred?.let { next ->
                        Button(onClick = { open(next) }) {
                            Text(stringResource(MR.strings.unified_next, next.chapter.preferredChapterName(next.manga)))
                        }
                    }
                }
                items(list.numbered, key = { it.preferred.chapter.id!! }) { ChapterRow(it, ::open) }
                if (list.extras.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(MR.strings.unified_extras),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    items(list.extras, key = { it.preferred.chapter.id!! }) { ChapterRow(it, ::open) }
                }
            }
        }
    }
}

@Composable
private fun ChapterRow(row: UnifiedSeries.Row, open: (UnifiedSeries.Edition) -> Unit) {
    val entry = row.preferred
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { open(entry) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.chapter.preferredChapterName(entry.manga),
                style = MaterialTheme.typography.titleMedium,
                color = if (row.read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val progress = when {
                row.read -> stringResource(MR.strings.read)
                entry.chapter.last_page_read > 0 -> stringResource(MR.strings.page_, entry.chapter.last_page_read + 1)
                else -> stringResource(MR.strings.unread)
            }
            Text(stringResource(entry.server) + " · " + progress, style = MaterialTheme.typography.bodySmall)
        }
        if (row.editions.size > 1) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) MR.strings.stats_calendar_show_less else MR.strings.unified_editions))
            }
        }
    }
    if (expanded) {
        row.editions.filter { it !== entry }.forEach { alternate ->
            TextButton(onClick = { open(alternate) }) {
                val label = listOfNotNull(
                    stringResource(alternate.server),
                    alternate.chapter.preferredChapterName(alternate.manga),
                    alternate.chapter.scanlator,
                )
                Text(label.joinToString(" · "))
            }
        }
    }
    HorizontalDivider()
}
