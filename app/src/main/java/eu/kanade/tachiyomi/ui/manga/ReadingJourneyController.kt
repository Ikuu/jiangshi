package eu.kanade.tachiyomi.ui.manga

import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.pluralStringResource
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import java.text.DecimalFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.injectLazy
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.manga.interactor.GetManga
import yokai.domain.stats.JourneyDay
import yokai.domain.stats.interactor.GetFinishedSeries
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold
import yokai.presentation.stats.Card
import yokai.presentation.stats.formatReadTime

class ReadingJourneyController(bundle: Bundle) : BaseComposeController(bundle) {
    constructor(id: Long) : this(Bundle().apply { putLong("series", id) })

    private val getManga: GetManga by injectLazy()
    private val getChapter: GetChapter by injectLazy()
    private val sessions: GetReadingSessions by injectLazy()
    private val finished: GetFinishedSeries by injectLazy()

    private class Journey(val manga: Manga, val chapters: Map<String, Chapter>, val days: List<JourneyDay>)

    @Composable
    override fun ScreenContent() {
        val id = args.getLong("series")
        val journey by produceState<Result<Journey>?>(null, id) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val manga = checkNotNull(getManga.awaitById(id))
                    val all = sessions.awaitAll()
                    val series = all.filter { it.mangaSource == manga.source && it.mangaUrl == manga.url }
                    val finish = finished.await(series).firstOrNull()
                    Journey(
                        manga,
                        getChapter.awaitAll(id, filterScanlators = false).associateBy { it.url },
                        JourneyDay.timeline(all, manga.source, manga.url, finish, ZoneId.systemDefault()),
                    )
                }.onFailure { if (it is CancellationException) throw it }
            }
        }
        YokaiScaffold(
            title = stringResource(MR.strings.reading_journey),
            onNavigationIconClicked = { router.handleBack() },
            appBarType = AppBarType.SMALL,
        ) { padding ->
            val data = journey?.getOrNull()
            Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                if (data == null || data.days.isEmpty()) {
                    val message = when {
                        journey == null -> MR.strings.loading
                        data == null -> MR.strings.unknown_error
                        else -> MR.strings.stats_empty_title
                    }
                    Text(stringResource(message))
                    return@Column
                }
                var highlights by rememberSaveable { mutableStateOf(false) }
                var newest by rememberSaveable { mutableStateOf(true) }
                val days = remember(data, highlights, newest) {
                    val rows = if (highlights) data.days.filter { it.highlight } else data.days
                    if (newest) rows else rows.asReversed()
                }
                val date = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
                key(highlights, newest) {
                    LazyColumn {
                        item {
                            Card {
                                Text(data.manga.title, style = MaterialTheme.typography.titleLarge)
                                val count = data.days.size
                                if (count > 1) Text(date.format(data.days.last().day.date) + " – " + date.format(data.days.first().day.date))
                                val duration = LocalContext.current.formatReadTime(data.days.sumOf { it.day.time })
                                val read = stringResource(MR.strings.journey_days, pluralStringResource(MR.plurals.stats_days, count, count))
                                Text("$read · $duration", style = MaterialTheme.typography.bodyMedium)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(highlights, { highlights = !highlights }, label = { Text(stringResource(MR.strings.journey_highlights)) })
                                TextButton(onClick = { newest = !newest }) {
                                    Text(stringResource(if (newest) MR.strings.journey_reverse else MR.strings.journey_forward))
                                }
                            }
                        }
                        items(days, key = { it.day.date.toEpochDay() }) { row ->
                            Day(row, data, date)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Day(row: JourneyDay, data: Journey, date: DateTimeFormatter) {
        val day = row.day
        val colors = MaterialTheme.colorScheme
        var expanded by rememberSaveable { mutableStateOf(false) }
        val more = day.chapters.size > 4
        Column(
            Modifier.fillMaxWidth().drawBehind {
                val x = 7.dp.toPx()
                drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                drawCircle(if (row.highlight) colors.primary else colors.outline, 5.dp.toPx(), Offset(x, 22.dp.toPx()))
            }.clickable(enabled = more) { expanded = !expanded }.padding(start = 26.dp, top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(MR.strings.reading_history_day, date.format(day.date), LocalContext.current.formatReadTime(day.time)),
                style = MaterialTheme.typography.titleMedium,
            )
            val events = listOfNotNull(
                if (row.first) stringResource(MR.strings.journey_start) else null,
                if (row.daysAway > 0) stringResource(
                    MR.strings.journey_return, pluralStringResource(MR.plurals.stats_days, row.daysAway, row.daysAway),
                ) else null,
                if (row.biggestBinge > 0) stringResource(
                    MR.strings.journey_binge, pluralStringResource(MR.plurals.chapters_plural, row.biggestBinge, row.biggestBinge.toString()),
                ) else null,
                if (row.rereads > 0) stringResource(
                    MR.strings.journey_reread, pluralStringResource(MR.plurals.chapters_plural, row.rereads, row.rereads.toString()),
                ) else null,
                if (row.finished) stringResource(MR.strings.journey_finish) else null,
            )
            events.forEach { Text(it, color = colors.primary, style = MaterialTheme.typography.labelLarge) }
            val format = remember { DecimalFormat("#.###") }
            val chapters = if (expanded) day.chapters else day.chapters.take(4)
            val names = chapters.map { session ->
                data.chapters[session.chapterUrl]?.preferredChapterName(data.manga)
                    ?: if (session.chapterNumber >= 0) "#${format.format(session.chapterNumber)}" else stringResource(MR.strings.chapter_not_found)
            }
            val rest = if (more && !expanded) " " + stringResource(MR.strings.reading_history_more, day.chapters.size - 4) else ""
            Text(names.joinToString(", ") + rest, style = MaterialTheme.typography.bodyMedium)
            val count = day.finishedChapterUrls.size
            val pages = pluralStringResource(MR.plurals.pages_plural, day.pagesRead, day.pagesRead)
            val details = if (count > 0) pluralStringResource(MR.plurals.reading_history_finished, count, count) + " · " + pages else pages
            Text(details, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
