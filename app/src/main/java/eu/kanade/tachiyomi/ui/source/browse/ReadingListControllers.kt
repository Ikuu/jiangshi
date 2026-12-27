package eu.kanade.tachiyomi.ui.source.browse

import android.app.Activity
import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Logger
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.pluralStringResource
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.kavita.KavitaReadingLists
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.w
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.injectLazy
import yokai.domain.manga.models.MangaCover as CoverData
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold
import yokai.presentation.manga.components.MangaCover
import yokai.presentation.manga.components.MangaCoverRatio

/** The reading lists on a Kavita server. */
class ReadingListsController(bundle: Bundle) : BaseComposeController(bundle) {
    constructor(sourceId: Long) : this(Bundle().apply { putLong(SOURCE, sourceId) })

    private val tracks: TrackManager by injectLazy()

    @Composable
    override fun ScreenContent() {
        val sourceId = args.getLong(SOURCE)
        val readingLists = tracks.kavitaReadingLists
        LoadingScreen(
            title = stringResource(MR.strings.reading_lists),
            empty = MR.strings.reading_lists_empty,
            refresh = 0,
            onBack = { router.handleBack() },
            load = { readingLists.lists(sourceId).map { it to readingLists.listCover(sourceId, it) } },
        ) { lists, padding ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                itemsIndexed(lists) { _, (list, cover) ->
                    EntryRow(
                        cover = cover,
                        title = list.title,
                        subtitle = pluralStringResource(MR.plurals.reading_list_entries, list.itemCount, list.itemCount),
                        onClick = {
                            val session = KavitaReadingLists.Session(list.id, list.title)
                            router.pushController(ReadingListController(sourceId, session).withFadeTransaction())
                        },
                    )
                }
            }
        }
    }
}

/** The chapters on one reading list, in order, with a button to carry on from the first unread one. */
class ReadingListController(bundle: Bundle) : BaseComposeController(bundle) {
    constructor(sourceId: Long, list: KavitaReadingLists.Session) : this(
        Bundle().apply {
            putLong(SOURCE, sourceId)
            putInt(LIST, list.id)
            putString(TITLE, list.title)
        },
    )

    private val tracks: TrackManager by injectLazy()

    /** Goes up on coming back from the reader, to show what's been read since */
    private var refresh by mutableIntStateOf(0)

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        refresh++
    }

    @Composable
    override fun ScreenContent() {
        val sourceId = args.getLong(SOURCE)
        val session = KavitaReadingLists.Session(args.getInt(LIST), args.getString(TITLE).orEmpty())
        val readingLists = tracks.kavitaReadingLists
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var opening by remember { mutableStateOf(false) }

        fun open(entry: KavitaReadingLists.Entry) {
            if (opening) return
            opening = true
            scope.launch {
                try {
                    val next = withContext(Dispatchers.IO) { readingLists.open(sourceId, entry.item, session) }
                    if (next == null) {
                        context.toast(MR.strings.reading_list_open_error)
                    } else {
                        startActivity(ReaderActivity.newIntent(context, next.manga, next.chapter, readingList = session))
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Logger.w(e) { "Could not open a chapter from reading list ${session.id}" }
                    context.toast(MR.strings.reading_list_open_error)
                } finally {
                    opening = false
                }
            }
        }

        LoadingScreen(
            title = session.title,
            empty = MR.strings.reading_list_empty,
            refresh = refresh,
            onBack = { router.handleBack() },
            load = { readingLists.entries(sourceId, session.id) },
        ) { entries, padding ->
            val next = entries.firstOrNull { !it.read }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(MR.strings.reading_list_progress, entries.count { it.read }, entries.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (next != null) {
                            Button(onClick = { open(next) }, enabled = !opening) {
                                Text(stringResource(MR.strings.unified_next, next.name()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                itemsIndexed(entries) { index, entry ->
                    EntryRow(
                        cover = entry.cover,
                        title = "${index + 1}. ${entry.name()}",
                        subtitle = when {
                            entry.read -> stringResource(MR.strings.read)
                            entry.isStarted -> stringResource(MR.strings.page_x_of_y, entry.item.pagesRead + 1, entry.item.pagesTotal)
                            else -> stringResource(MR.strings.unread)
                        },
                        read = entry.read,
                        onClick = { open(entry) },
                    )
                }
            }
        }
    }
}

/** Such as "Some Series · Issue #36". */
private fun KavitaReadingLists.Entry.name() =
    listOfNotNull(item.seriesName, (item.title ?: item.chapterTitleName)?.takeIf { it.isNotBlank() }).joinToString(" · ")

/** Loads a list from the server, again whenever [refresh] changes, keeping what's shown until it's done. */
@Composable
private fun <T> LoadingScreen(
    title: String,
    empty: StringResource,
    refresh: Int,
    onBack: () -> Unit,
    load: suspend () -> List<T>,
    content: @Composable (List<T>, PaddingValues) -> Unit,
) {
    var loaded by remember { mutableStateOf<List<T>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, attempt) {
        failed = false
        try {
            loaded = withContext(Dispatchers.IO) { load() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not get reading lists" }
            failed = true
        }
    }
    YokaiScaffold(title = title, onNavigationIconClicked = onBack, appBarType = AppBarType.SMALL) { padding ->
        val items = loaded
        if (!items.isNullOrEmpty()) {
            content(items, padding)
            return@YokaiScaffold
        }
        Box(Modifier.padding(padding).padding(24.dp).fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(MR.strings.reading_lists_error))
                    TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.retry)) }
                }
                items == null -> CircularProgressIndicator()
                else -> Text(stringResource(empty))
            }
        }
    }
}

@Composable
private fun EntryRow(cover: CoverData?, title: String, subtitle: String, onClick: () -> Unit, read: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover(cover, Modifier.width(48.dp), ratio = MangaCoverRatio.BOOK, shape = RoundedCornerShape(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (read) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (read) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

private const val SOURCE = "source"
private const val LIST = "list"
private const val TITLE = "title"
