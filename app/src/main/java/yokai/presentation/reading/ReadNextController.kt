package yokai.presentation.reading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.Navigator
import dev.icerock.moko.resources.compose.pluralStringResource
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.util.compose.LocalRouter
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import yokai.domain.stats.ReadingSuggestion
import yokai.domain.stats.TripPack
import yokai.domain.stats.TripSeries
import yokai.i18n.MR
import yokai.presentation.manga.components.MangaCover
import yokai.presentation.manga.components.MangaCoverRatio
import yokai.presentation.stats.Card
import yokai.presentation.stats.CardTitle
import yokai.presentation.stats.ChoiceRow
import yokai.presentation.stats.Message
import yokai.presentation.stats.formatReadTime
import yokai.util.Screen

/** What to read next: chapters that fit the time there is, enough for a trip, and series left behind. */
class ReadNextController : BaseComposeController() {
    @Composable
    override fun ScreenContent() {
        Navigator(screen = ReadNextScreen())
    }
}

private class ReadNextScreen : Screen() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val router = LocalRouter.current
        val screenModel = rememberScreenModel { ReadNextScreenModel() }
        val state by screenModel.state.collectAsState()
        val time = remember(context) { { ms: Long -> context.formatReadTime(ms) } }
        val openManga: (Manga) -> Unit = { router?.pushController(MangaDetailsController(it).withFadeTransaction()) }

        // Reload on every visit, so coming back from the reader moves on from what was read
        LaunchedEffect(Unit) { screenModel.refresh() }

        val success = state as? ReadNextScreenModel.State.Success
        CardListScreen(stringResource(MR.strings.read_next), loading = success == null) {
            if (success == null) return@CardListScreen
            if (!success.hasUnread) {
                item(key = "empty") { Message(stringResource(MR.strings.read_next_empty), null) }
                return@CardListScreen
            }
            item(key = "suggestions") { SuggestionsCard(success.suggestions, time, openManga) }
            if (success.suggestions.isNotEmpty()) {
                item(key = "trip_pack") {
                    TripPackCard(success.trip, time, screenModel::toDownload, screenModel::download, openManga)
                }
            }
            if (success.stalled.isNotEmpty()) {
                item(key = "stalled") {
                    Card {
                        CardTitle(stringResource(MR.strings.stats_stalled))
                        success.stalled.forEach { SeriesRow(it, null, openManga) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesRow(manga: Manga, detail: String?, openManga: (Manga) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { openManga(manga) }.padding(vertical = 6.dp),
    ) {
        MangaCover(data = manga, ratio = MangaCoverRatio.BOOK, shape = RoundedCornerShape(6.dp), modifier = Modifier.width(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                manga.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (detail == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SuggestionsCard(choices: List<ReadingSuggestion>, time: (Long) -> String, openManga: (Manga) -> Unit) {
    var minutes by rememberSaveable { mutableStateOf(15) }
    val matches = remember(choices, minutes) { ReadingSuggestion.forMinutes(choices, minutes) }
    Card {
        CardTitle(stringResource(MR.strings.stats_read_next))
        if (choices.isEmpty()) {
            Text(stringResource(MR.strings.stats_need_pace), style = MaterialTheme.typography.bodyMedium)
            return@Card
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceRow(
                options = listOf(5, 15, 30, 60).map { it to stringResource(MR.strings.stats_duration_minutes, it) },
                selected = minutes,
                onSelect = { minutes = it },
            )
            if (matches.isEmpty()) {
                Text(stringResource(MR.strings.stats_no_fit), style = MaterialTheme.typography.bodyMedium)
            }
            Column {
                matches.forEach { pick ->
                    SeriesRow(pick.manga, stringResource(MR.strings.stats_estimate, pick.chapter.name, time(pick.duration)), openManga)
                }
            }
        }
    }
}

/** Picks chapters to fill a trip, and downloads the ones that aren't on the device yet. */
@Composable
private fun TripPackCard(
    series: List<TripSeries>,
    time: (Long) -> String,
    toDownload: (List<TripSeries>) -> List<TripSeries>,
    onDownload: (List<TripSeries>) -> Unit,
    openManga: (Manga) -> Unit,
) {
    var hours by rememberSaveable { mutableStateOf(3) }
    val pack = remember(series, hours) { TripPack.pack(series, hours * 3_600_000L) }
    // Queueing goes on in the background, so remember that this one was asked for
    var requested by remember(pack) { mutableStateOf(false) }
    val missing = remember(pack) { toDownload(pack).sumOf { it.chapters.size } }
    Card {
        CardTitle(stringResource(MR.strings.trip_pack))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(MR.strings.trip_pack_info),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChoiceRow(
                options = listOf(1, 2, 3, 5, 8).map { it to stringResource(MR.strings.trip_pack_hours, it) },
                selected = hours,
                onSelect = { hours = it },
            )
            if (pack.isEmpty()) {
                Text(stringResource(MR.strings.stats_no_fit), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            Column {
                pack.forEach { pick ->
                    val count = pluralStringResource(MR.plurals.trip_pack_chapters, pick.chapters.size, pick.chapters.size)
                    SeriesRow(pick.manga, stringResource(MR.strings.stats_estimate, count, time(pick.duration)), openManga)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(MR.strings.trip_pack_total, time(pack.sumOf { it.duration })),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = {
                        onDownload(pack)
                        requested = true
                    },
                    enabled = missing > 0 && !requested,
                ) {
                    Text(
                        when {
                            requested -> stringResource(MR.strings.trip_pack_queued)
                            missing > 0 -> pluralStringResource(MR.plurals.trip_pack_download, missing, missing)
                            else -> stringResource(MR.strings.trip_pack_ready)
                        },
                    )
                }
            }
        }
    }
}
