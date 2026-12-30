package eu.kanade.tachiyomi.ui.manga

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.database.models.resolveReadingMode
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.reader.loader.ChapterLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.settings.PageLayout
import eu.kanade.tachiyomi.ui.reader.settings.ReadingModeType
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import eu.kanade.tachiyomi.util.system.ImageUtil
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.chapter.interactor.GetChapter
import yokai.domain.history.interactor.GetHistory
import yokai.domain.manga.interactor.GetManga
import yokai.i18n.MR
import yokai.presentation.AppBarType
import yokai.presentation.YokaiScaffold

/** Uses the page loader alone so previewing never starts a reading timer or sends progress. */
class PreviouslyOnController(bundle: Bundle) : BaseComposeController(bundle) {
    constructor(id: Long) : this(Bundle().apply { putLong("series", id) })

    @Composable
    override fun ScreenContent() {
        val id = args.getLong("series")
        val context = LocalContext.current
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        var attempt by remember { mutableIntStateOf(0) }
        var preview by remember { mutableStateOf<Preview?>(null) }
        var error by remember { mutableStateOf(false) }
        var empty by remember { mutableStateOf(false) }
        LaunchedEffect(id, attempt, landscape) {
            error = false
            try {
                preview = withContext(Dispatchers.IO) {
                    val manga = Injekt.get<GetManga>().awaitById(id) ?: return@withContext null
                    val chapter = PreviouslyOn.lastChapter(
                        Injekt.get<GetHistory>().awaitAllByMangaId(id),
                        Injekt.get<GetChapter>().awaitAll(id, true),
                    ) ?: return@withContext null
                    val preferences = Injekt.get<PreferencesHelper>()
                    val mode = manga.resolveReadingMode(preferences.defaultReadingMode(manga.source))
                    val layout = PreviewLayout.forReader(ReadingModeType.fromPreference(mode.effective), preferences, landscape)
                    val reader = ReaderChapter(chapter)
                    val loader = ChapterLoader(
                        context.applicationContext, Injekt.get(), Injekt.get(), manga,
                        Injekt.get<SourceManager>().getOrStub(manga.source), preview = true,
                    )
                    try {
                        loader.loadChapter(reader)
                        val pages = checkNotNull(reader.pages)
                        val range = PreviouslyOn.pages(chapter, pages.size)
                        if (range.isEmpty()) return@withContext null
                        val images = range.associateWith { decode(pages[it]) }
                        Preview(chapter.preferredChapterName(context, manga, preferences), layout, layout.sheets(range, images))
                    } finally {
                        reader.pageLoader?.recycle()
                    }
                }
                empty = preview == null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            }
        }

        YokaiScaffold(
            title = stringResource(MR.strings.previously_on),
            onNavigationIconClicked = { router.handleBack() },
            appBarType = AppBarType.SMALL,
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                val current = preview
                when {
                    empty -> Text(stringResource(MR.strings.preview_empty))
                    error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(MR.strings.decode_image_error))
                        TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.retry)) }
                    }
                    current == null -> CircularProgressIndicator()
                    else -> PreviewContent(current) { router.handleBack() }
                }
            }
        }
    }

    private suspend fun decode(page: ReaderPage): Bitmap = coroutineScope {
        val job = launch { checkNotNull(page.chapter.pageLoader).loadPage(page) }
        try {
            check(page.statusFlow.first { it is Page.State.Ready || it is Page.State.Error } is Page.State.Ready)
            val stream = checkNotNull(page.stream)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            stream().use { BitmapFactory.decodeStream(it, null, options) }
            options.inJustDecodeBounds = false
            options.inSampleSize = sampleSize(options.outWidth, options.outHeight)
            stream().use { BitmapFactory.decodeStream(it, null, options) } ?: decodeUnsupported(stream)
        } finally {
            job.cancel()
        }
    }

    /** Formats Android can't open itself, such as JPEG XL, using the reader's decoder. */
    private fun decodeUnsupported(stream: () -> InputStream): Bitmap {
        val decoder = checkNotNull(stream().source().buffer().use { ImageUtil.newDecoder(it) })
        return try {
            checkNotNull(decoder.decode(sampleSize = sampleSize(decoder.width, decoder.height)))
        } finally {
            decoder.recycle()
        }
    }

    /** Up to three images share the preview, so this bounds both the longest edge and total pixels of each. */
    private fun sampleSize(width: Int, height: Int): Int {
        var size = 1
        while (maxOf(width, height) / size > 4096 || (width / size).toLong() * (height / size) > 3_000_000) size *= 2
        return size
    }
}

private class Preview(val title: String, val layout: PreviewLayout, val sheets: List<Sheet>)
private class Sheet(val pages: IntRange, val images: List<Bitmap>)

private fun PreviewLayout.sheets(range: IntRange, images: Map<Int, Bitmap>): List<Sheet> {
    fun wide(index: Int) = images.getValue(index).let { it.width > it.height }
    return spreads(range, ::wide).flatMap { pages ->
        if (layout == PageLayout.SPLIT_PAGES && wide(pages.first)) {
            val image = images.getValue(pages.first)
            val middle = image.width / 2
            val halves = listOf(
                Bitmap.createBitmap(image, 0, 0, middle, image.height),
                Bitmap.createBitmap(image, middle, 0, image.width - middle, image.height),
            )
            (if (rightPageFirst) halves.reversed() else halves).map { Sheet(pages, listOf(it)) }
        } else {
            val pair = pages.map(images::getValue)
            listOf(Sheet(pages, if (rightPageFirst) pair.reversed() else pair))
        }
    }
}

@Composable
private fun PreviewContent(preview: Preview, close: () -> Unit) {
    val layout = preview.layout
    val sheets = preview.sheets
    val scope = rememberCoroutineScope()
    var savedPage by rememberSaveable { mutableIntStateOf(sheets.first().pages.first) }
    val initial = sheets.indexOfFirst { savedPage in it.pages }.coerceAtLeast(0)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(preview.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(stringResource(MR.strings.preview_hint), style = MaterialTheme.typography.bodySmall)
        // Navigation follows the book even when the device language runs the other way.
        val direction = if (layout.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            val content = Modifier.weight(1f).fillMaxWidth()
            if (layout.continuous) {
                val state = rememberLazyListState(initialFirstVisibleItemIndex = initial)
                val gap = if (layout.mode == ReadingModeType.CONTINUOUS_VERTICAL) 15.dp else 0.dp
                LazyColumn(
                    state = state,
                    modifier = content,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    items(sheets) { sheet ->
                        Image(
                            sheet.images.single().asImageBitmap(), preview.title,
                            modifier = Modifier.fillMaxWidth(1f - layout.sidePadding.coerceIn(0, 49) / 50f),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
                val index by remember(state, sheets) {
                    derivedStateOf {
                        val info = state.layoutInfo
                        when {
                            info.visibleItemsInfo.isEmpty() -> 0
                            !state.canScrollForward -> sheets.lastIndex
                            !state.canScrollBackward -> 0
                            else -> info.visibleItemsInfo.maxBy { item ->
                                minOf(item.offset + item.size, info.viewportEndOffset) -
                                    maxOf(item.offset, info.viewportStartOffset)
                            }.index
                        }
                    }
                }
                Navigation(sheets, index, close) { scope.launch { state.animateScrollToItem(it) } }
            } else {
                key(layout.layout) {
                    val pager = rememberPagerState(initialPage = initial, pageCount = { sheets.size })
                    LaunchedEffect(pager.settledPage) { savedPage = sheets[pager.settledPage].pages.first }
                    val vertical = layout.mode == ReadingModeType.VERTICAL
                    if (vertical) {
                        VerticalPager(state = pager, modifier = content) { SheetImage(sheets[it], preview.title, vertical = true) }
                    } else {
                        HorizontalPager(state = pager, modifier = content) { SheetImage(sheets[it], preview.title, vertical = false) }
                    }
                    Navigation(sheets, pager.currentPage, close) { scope.launch { pager.animateScrollToPage(it) } }
                }
            }
        }
    }
}

@Composable
private fun SheetImage(sheet: Sheet, title: String, vertical: Boolean) {
    if (sheet.images.size == 2) {
        // The images are already ordered physically from left to right.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxSize()) {
                sheet.images.forEachIndexed { index, bitmap ->
                    Image(
                        bitmap.asImageBitmap(), title,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        alignment = if (index == 0) Alignment.CenterEnd else Alignment.CenterStart,
                    )
                }
            }
        }
    } else {
        Image(
            sheet.images.single().asImageBitmap(), title,
            modifier = if (vertical) Modifier.fillMaxSize() else Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            contentScale = if (vertical) ContentScale.Fit else ContentScale.FillWidth,
        )
    }
}

@Composable
private fun Navigation(sheets: List<Sheet>, index: Int, close: () -> Unit, move: (Int) -> Unit) {
    val pages = sheets[index].pages
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        TextButton(enabled = index > 0, onClick = { move(index - 1) }) {
            Text(stringResource(MR.strings.previous))
        }
        if (pages.first == pages.last) {
            Text(stringResource(MR.strings.page_, pages.first + 1))
        } else {
            Text(stringResource(MR.strings.pages_, "${pages.first + 1}–${pages.last + 1}"))
        }
        if (index < sheets.lastIndex) {
            TextButton(onClick = { move(index + 1) }) { Text(stringResource(MR.strings.next)) }
        } else {
            TextButton(onClick = close) { Text(stringResource(MR.strings.close)) }
        }
    }
}
