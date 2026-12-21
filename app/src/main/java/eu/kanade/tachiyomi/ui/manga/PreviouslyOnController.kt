package eu.kanade.tachiyomi.ui.manga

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import eu.kanade.tachiyomi.ui.reader.loader.ChapterLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        var offset by rememberSaveable { mutableIntStateOf(0) }
        var attempt by remember { mutableIntStateOf(0) }
        var bitmap by remember { mutableStateOf<Bitmap?>(null) }
        var range by remember { mutableStateOf(IntRange.EMPTY) }
        var title by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }
        var empty by remember { mutableStateOf(false) }
        LaunchedEffect(id, attempt) {
            error = false
            try {
                val manga = Injekt.get<GetManga>().awaitById(id)
                val chapter = PreviouslyOn.lastChapter(
                    Injekt.get<GetHistory>().awaitAllByMangaId(id),
                    Injekt.get<GetChapter>().awaitAll(id, true),
                )
                if (manga == null || chapter == null) {
                    empty = true
                    return@LaunchedEffect
                }
                title = chapter.preferredChapterName(context, manga, Injekt.get())
                val reader = ReaderChapter(chapter)
                val loader = ChapterLoader(
                    context.applicationContext, Injekt.get(), Injekt.get(), manga,
                    Injekt.get<SourceManager>().getOrStub(manga.source), preview = true,
                )
                try {
                    loader.loadChapter(reader)
                    val pages = checkNotNull(reader.pages)
                    range = PreviouslyOn.pages(chapter, pages.size)
                    offset = offset.coerceIn(0, range.last - range.first)
                    snapshotFlow { offset }.collectLatest {
                        bitmap = null
                        bitmap = withContext(Dispatchers.IO) { decode(pages[range.first + it]) }
                    }
                } finally {
                    reader.pageLoader?.recycle()
                }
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
            Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(stringResource(MR.strings.preview_hint), style = MaterialTheme.typography.bodySmall)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val image = bitmap
                    when {
                        empty -> Text(stringResource(MR.strings.preview_empty))
                        error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(MR.strings.decode_image_error))
                            TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.retry)) }
                        }
                        image == null -> CircularProgressIndicator()
                        else -> key(image) {
                            Image(
                                image.asImageBitmap(), title,
                                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                contentScale = ContentScale.FillWidth,
                            )
                        }
                    }
                }
                if (!range.isEmpty() && !error) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                        TextButton(enabled = offset > 0, onClick = { offset-- }) {
                            Text(stringResource(MR.strings.previous))
                        }
                        Text(stringResource(MR.strings.page_, range.first + offset + 1))
                        if (range.first + offset < range.last) {
                            TextButton(onClick = { offset++ }) { Text(stringResource(MR.strings.next)) }
                        } else {
                            TextButton(onClick = { router.handleBack() }) { Text(stringResource(MR.strings.close)) }
                        }
                    }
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
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 4096) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            checkNotNull(stream().use { BitmapFactory.decodeStream(it, null, options) })
        } finally {
            job.cancel()
        }
    }
}
