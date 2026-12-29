package eu.kanade.tachiyomi.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Logger
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.download.CheckDownloads
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import uy.kohesive.injekt.injectLazy
import yokai.domain.library.HealthFinding
import yokai.domain.library.LibraryHealth
import yokai.domain.library.LibraryIssue
import yokai.domain.manga.interactor.GetLibraryManga
import yokai.domain.stats.StatsSeriesRepository
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold
import yokai.presentation.stats.Meter

class LibraryHealthController : BaseComposeController() {
    private val library: GetLibraryManga by injectLazy()
    private val repository: StatsSeriesRepository by injectLazy()
    private val sources: SourceManager by injectLazy()
    private val tracks: TrackManager by injectLazy()
    private val downloads: DownloadManager by injectLazy()
    private val provider: DownloadProvider by injectLazy()

    private sealed interface Scan {
        data class Checking(val done: Int, val total: Int) : Scan
        data class Report(val findings: List<HealthFinding>, val total: Int) : Scan
        data object Failed : Scan
    }

    private fun scan(files: Boolean) = flow<Scan> {
        val rows = library.await().distinctBy { it.manga.id }.sortedBy { it.manga.title.lowercase() }
        val duplicates = LibraryHealth.duplicates(rows, tracks.linkedSeries::linkedTo)
        val checks = CheckDownloads(downloads, provider)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val results = mutableListOf<HealthFinding>()
        var done = 0
        for (batch in rows.chunked(50)) {
            val chapters = repository.getChapters(batch.mapNotNull { it.manga.id }, filterScanlators = true)
            for (row in batch) {
                if (files) emit(Scan.Checking(done, rows.size))
                val manga = row.manga
                val source = sources.get(manga.source)
                val visible = chapters[manga.id].orEmpty()
                val gaps = LibraryHealth.gaps(visible)
                val problems = checks.problems(manga, source, visible, files)
                val issues = LibraryHealth.issues(row, source == null, manga.id in duplicates, gaps, problems, today, zone)
                if (issues.isNotEmpty()) {
                    results.add(HealthFinding(manga, sources.getOrStub(manga.source).name, issues, gaps, problems))
                }
                done++
            }
        }
        emit(Scan.Report(results, rows.size))
    }.catch {
        Logger.w(it) { "Could not check library" }
        emit(Scan.Failed)
    }.flowOn(Dispatchers.IO)

    @Composable
    override fun ScreenContent() {
        var files by remember { mutableStateOf(false) }
        var attempt by remember { mutableStateOf(0) }
        var selected by rememberSaveable { mutableStateOf<LibraryIssue?>(null) }
        YokaiScaffold(
            title = stringResource(MR.strings.library_health),
            onNavigationIconClicked = { router.handleBack() },
            appBarType = AppBarType.SMALL,
        ) { padding ->
            Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                key(attempt) {
                    val result by remember { scan(files) }.collectAsState(initial = null)
                    when (val current = result) {
                        null -> CircularProgressIndicator()
                        Scan.Failed -> {
                            Text(stringResource(MR.strings.health_failed))
                            TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.retry)) }
                            if (files) {
                                TextButton(onClick = {
                                    files = false
                                    attempt++
                                }) { Text(stringResource(MR.strings.cancel)) }
                            }
                        }
                        is Scan.Checking -> {
                            Text(stringResource(MR.strings.health_scanning, current.done, current.total))
                            Meter(current.done.toFloat() / current.total, Modifier.padding(vertical = 12.dp))
                            TextButton(onClick = {
                                files = false
                                attempt++
                            }) { Text(stringResource(MR.strings.cancel)) }
                        }
                        is Scan.Report -> Report(current, files, selected, { selected = it }) { deep ->
                            files = deep
                            attempt++
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Report(
        report: Scan.Report,
        files: Boolean,
        selected: LibraryIssue?,
        select: (LibraryIssue?) -> Unit,
        rescan: (Boolean) -> Unit,
    ) {
        val rows = report.findings
        val matches = remember(selected, rows) { if (selected == null) rows else rows.filter { selected in it.issues } }
        val counts = remember(rows) { rows.flatMap { it.issues }.groupingBy { it }.eachCount() }
        Text(stringResource(MR.strings.health_summary, rows.size, report.total), style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (files) {
                Text(stringResource(MR.strings.health_checked), style = MaterialTheme.typography.labelLarge)
            } else {
                TextButton(onClick = { rescan(true) }) { Text(stringResource(MR.strings.health_scan)) }
            }
            TextButton(onClick = { rescan(files) }) { Text(stringResource(MR.strings.refresh)) }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(selected == null, { select(null) }, label = { Text(stringResource(MR.strings.all)) })
            }
            items(LibraryIssue.entries) { issue ->
                FilterChip(
                    selected == issue, { select(if (selected == issue) null else issue) },
                    label = { Text(stringResource(issue.label) + " · " + (counts[issue] ?: 0)) },
                )
            }
        }
        key(selected) {
            LazyColumn {
                item {
                    val hint = when {
                        selected != LibraryIssue.DOWNLOADS -> MR.strings.health_hint
                        files -> MR.strings.health_download_checked_hint
                        else -> MR.strings.health_download_hint
                    }
                    Text(
                        stringResource(hint), Modifier.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (matches.isEmpty()) Text(stringResource(MR.strings.health_clear))
                }
                items(matches, key = { it.manga.id!! }) { finding ->
                    HorizontalDivider()
                    Column(
                        Modifier.fillMaxWidth().clickable {
                            router.pushController(MangaDetailsController(finding.manga).withFadeTransaction())
                        }.padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(finding.manga.title, style = MaterialTheme.typography.titleMedium)
                        Text(finding.sourceName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        finding.issues.forEach { issue ->
                            Text(finding.detail(issue), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

private val LibraryIssue.label get() = when (this) {
    LibraryIssue.GAPS -> MR.strings.health_gaps
    LibraryIssue.DUPLICATE -> MR.strings.health_duplicates
    LibraryIssue.MISSING_SOURCE -> MR.strings.health_missing
    LibraryIssue.QUIET -> MR.strings.health_stale
    LibraryIssue.EMPTY -> MR.strings.health_empty
    LibraryIssue.DOWNLOADS -> MR.strings.health_downloads
}

@Composable
private fun HealthFinding.detail(issue: LibraryIssue) = when (issue) {
    LibraryIssue.GAPS -> stringResource(
        MR.strings.health_gap_detail,
        gaps.joinToString(limit = 8) { if (it.first == it.last) it.first.toString() else "${it.first}–${it.last}" },
    )
    LibraryIssue.DUPLICATE -> stringResource(MR.strings.health_duplicate_detail)
    LibraryIssue.MISSING_SOURCE -> stringResource(MR.strings.health_missing_detail)
    LibraryIssue.QUIET -> stringResource(MR.strings.health_stale_detail)
    LibraryIssue.EMPTY -> stringResource(MR.strings.health_empty_detail)
    LibraryIssue.DOWNLOADS -> {
        val names = downloads.take(4).map { it.preferredChapterName(manga) }
        val more = if (downloads.size > 4) " " + stringResource(MR.strings.reading_history_more, downloads.size - 4) else ""
        stringResource(MR.strings.health_download_detail, names.joinToString(", ") + more)
    }
}
