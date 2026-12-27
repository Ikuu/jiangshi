package eu.kanade.tachiyomi.ui.library

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Logger
import coil3.compose.AsyncImage
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.favourites.FavouritePage
import eu.kanade.tachiyomi.data.favourites.FavouritePages
import eu.kanade.tachiyomi.data.favourites.isSameChapter
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.injectLazy
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.manga.interactor.GetManga
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold

/** Pages saved from the reader, by series with the latest first. */
class FavouritePagesController : BaseComposeController() {
    private val favourites: FavouritePages by injectLazy()
    private val tracks: TrackManager by injectLazy()
    private val getManga: GetManga by injectLazy()
    private val getChapter: GetChapter by injectLazy()

    @Composable
    override fun ScreenContent() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val pages by remember { favourites.subscribe().flowOn(Dispatchers.IO) }.collectAsState(initial = null)
        // Images are saved after their pages when they come from a server, so look for them again once it's done
        var synced by remember { mutableStateOf(false) }
        var removing by remember { mutableStateOf<FavouritePage?>(null) }
        var opening by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { tracks.kavitaBookmarks.syncAll() }
            synced = true
        }

        fun open(page: FavouritePage) {
            if (opening) return
            opening = true
            scope.launch {
                try {
                    val found = withContext(Dispatchers.IO) { find(page) }
                    if (found == null) {
                        context.toast(MR.strings.favourite_page_missing)
                    } else {
                        startActivity(ReaderActivity.newIntent(context, found.first, found.second, page = page.page))
                    }
                } finally {
                    opening = false
                }
            }
        }

        removing?.let { page ->
            AlertDialog(
                onDismissRequest = { removing = null },
                text = { Text(stringResource(MR.strings.favourite_page_remove_confirm)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            removing = null
                            remove(page)
                        },
                    ) { Text(stringResource(MR.strings.remove)) }
                },
                dismissButton = {
                    TextButton(onClick = { removing = null }) { Text(stringResource(MR.strings.cancel)) }
                },
            )
        }

        YokaiScaffold(
            title = stringResource(MR.strings.favourite_pages),
            onNavigationIconClicked = { router.handleBack() },
            appBarType = AppBarType.SMALL,
        ) { padding ->
            val all = pages ?: return@YokaiScaffold
            if (all.isEmpty()) {
                Box(Modifier.padding(padding).padding(24.dp).fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(MR.strings.favourite_pages_empty))
                }
                return@YokaiScaffold
            }
            val series = remember(all) { all.groupBy { it.source to it.mangaUrl }.values.toList() }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                series.forEach { ofSeries ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            ofSeries.first().mangaTitle,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(ofSeries) { page ->
                        val image = remember(page, synced) { favourites.image(page).takeIf { it.exists() } }
                        PageItem(page, image, onClick = { open(page) }, onLongClick = { removing = page })
                    }
                }
            }
        }
    }

    private fun remove(page: FavouritePage) {
        val bookmarks = tracks.kavitaBookmarks
        val onServer = bookmarks.accepts(page.source)
        launchIO {
            favourites.remove(page, onServer)
            if (onServer && !bookmarks.sync(page.source)) {
                applicationContext?.let(DelayedTrackingUpdateJob::setupTask)
            }
        }
    }

    /** The page's chapter. One bookmarked on Kavita can be from a series that isn't in the app yet, so it's added. */
    private suspend fun find(page: FavouritePage): Pair<Manga, Chapter>? {
        val saved = getManga.awaitByUrlAndSource(page.mangaUrl, page.source)
        saved?.id?.let { id ->
            getChapter.awaitAll(id, false).find { isSameChapter(page, it) }?.let { return saved to it }
        }
        if (!tracks.kavitaBookmarks.accepts(page.source)) return null
        return try {
            val related = tracks.kavitaRelated
            val manga = related.seriesFor(page.source, page.mangaUrl, page.mangaTitle)
            related.chaptersOf(manga) { chapters -> chapters.any { isSameChapter(page, it) } }
                .find { isSameChapter(page, it) }?.let { manga to it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.w(e) { "Could not get the chapter of a favourite page" }
            null
        }
    }
}

@Composable
private fun PageItem(page: FavouritePage, image: Any?, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.clip(shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        AsyncImage(
            model = image,
            contentDescription = null,
            placeholder = ColorPainter(Color(0x1F888888)),
            error = ColorPainter(Color(0x1F888888)),
            fallback = ColorPainter(Color(0x1F888888)),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape),
        )
        Text(
            stringResource(MR.strings.page_, page.page + 1),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            page.chapterName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}
