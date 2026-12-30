package eu.kanade.tachiyomi.ui.reader.loader

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.util.system.isBrokenHeif
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.withIOContext
import java.io.IOException
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import okio.buffer
import okio.source
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Loader used to load chapters from an online source.
 */
class HttpPageLoader(
    private val chapter: ReaderChapter,
    private val source: HttpSource,
    private val chapterCache: ChapterCache = Injekt.get(),
    private val preferences: PreferencesHelper = Injekt.get(),
    preview: Boolean = false,
    private val onPagesReplaced: () -> Unit = {},
) : PageLoader() {

    override val isLocal: Boolean = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * A queue used to manage requests one by one while allowing priorities.
     */
    private val queue = PriorityBlockingQueue<PriorityPage>()

    private val preloadSize = if (preview) 0 else preferences.preloadSize().get()

    init {
        scope.launchIO {
            flow {
                while (true) {
                    emit(runInterruptible { queue.take() }.page)
                }
            }
                .filter { it.status is Page.State.Queue }
                .collect {
                    _loadPage(it)
                }
        }
    }

    /**
     * Recycles this loader and the active subscriptions and queue.
     */
    override fun recycle() {
        super.recycle()
        scope.cancel()
        queue.clear()

        // Cache current page list progress for online chapters to allow a faster reopen
        pagesToSave()?.let { pagesToSave ->
            launchIO {
                try {
                    chapterCache.putPageListToCache(chapter.chapter, pagesToSave)
                } catch (e: Throwable) {
                    if (e is CancellationException) {
                        throw e
                    }
                }
            }
        }
    }

    /**
     * The page list to keep for next time, without reader information, or null if none of its pages loaded.
     * Some sources answer a failed request with made-up pages, and keeping those would break the chapter
     * until they left the cache.
     */
    internal fun pagesToSave(): List<Page>? = chapter.pages
        ?.takeIf { pages -> pages.any { it.status is Page.State.Ready } }
        ?.map { Page(it.index, it.url, it.imageUrl) }

    /**
     * Returns the page list for a chapter. The cached list is only used while some of its images are cached
     * too, or if the source can't be reached. Otherwise it saves little, and may not be valid any more.
     */
    override suspend fun getPages(): List<ReaderPage> {
        val cachedPages = try {
            chapterCache.getPageListFromCache(chapter.chapter)
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            null
        }
        val pages = if (cachedPages != null && cachedPages.any(::isImageCached)) {
            cachedPages
        } else {
            try {
                source.getPageList(chapter.chapter)
            } catch (e: Throwable) {
                if (e is CancellationException || cachedPages == null) {
                    throw e
                }
                cachedPages
            }
        }
        return pages.toReaderPages()
    }

    private fun List<Page>.toReaderPages() = mapIndexed { index, page ->
        // Don't trust sources and use our own indexing
        ReaderPage(index, page.url, page.imageUrl)
    }

    private fun isImageCached(page: Page): Boolean = page.imageUrl?.let(chapterCache::isImageInCache) == true

    /**
     * Loads a page through the queue. Handles re-enqueueing pages if they were evicted from the cache.
     */
    override suspend fun loadPage(page: ReaderPage) = withIOContext {
        val imageUrl = page.imageUrl

        // Check if the image has been deleted
        if (page.status is Page.State.Ready && imageUrl != null && !chapterCache.isImageInCache(imageUrl)) {
            page.status = Page.State.Queue
        }

        // Automatically retry failed pages when subscribed to this page
        if (page.status is Page.State.Error) {
            page.status = Page.State.Queue
        }

        val queuedPages = mutableListOf<PriorityPage>()
        if (page.status is Page.State.Queue) {
            queuedPages += PriorityPage(page, 1).also { queue.offer(it) }
        }
        queuedPages += preloadNextPages(page, preloadSize)

        suspendCancellableCoroutine<Nothing> { continuation ->
            continuation.invokeOnCancellation {
                queuedPages.forEach {
                    if (it.page.status is Page.State.Queue) {
                        queue.remove(it)
                    }
                }
            }
        }
    }

    /**
     * Preloads the given [amount] of pages after the [currentPage] with a lower priority.
     * @return a list of [PriorityPage] that were added to the [queue]
     */
    private fun preloadNextPages(currentPage: ReaderPage, amount: Int): List<PriorityPage> {
        val pageIndex = currentPage.index
        val pages = currentPage.chapter.pages ?: return emptyList()
        if (pageIndex == pages.lastIndex) return emptyList()

        return pages
            .subList(pageIndex + 1, min(pageIndex + 1 + amount, pages.size))
            .mapNotNull {
                if (it.status is Page.State.Queue) {
                    PriorityPage(it, 0).apply { queue.offer(this) }
                } else {
                    null
                }
            }
    }

    /**
     * Retries a page. This method is only called from user interaction on the viewer. A failed page asks the
     * source for the chapter's pages again first, in case its address has changed or was never right.
     */
    override fun retryPage(page: ReaderPage) {
        if (page.status !is Page.State.Error) {
            queue.offer(PriorityPage(page, 2))
            return
        }
        page.status = Page.State.LoadPage
        scope.launchIO {
            val freshPages = try {
                source.getPageList(chapter.chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                Logger.w(e) { "Could not reload the page list" }
                emptyList()
            }
            if (!replacePages(freshPages)) {
                val pages = chapter.pages.orEmpty()
                if (freshPages.size == pages.size) {
                    freshPages.getOrNull(page.index)?.imageUrl?.let { page.imageUrl = it }
                }
                page.status = Page.State.Queue
                queue.offer(PriorityPage(page, 2))
            }
        }
    }

    /**
     * Uses [freshPages] in place of the chapter's pages if they're a fuller list and none of the current ones
     * loaded. Anything else is kept, as a source that can't be reached may make up a shorter list.
     */
    private fun replacePages(freshPages: List<Page>): Boolean {
        val pages = chapter.pages ?: return false
        if (freshPages.size <= pages.size || pages.any { it.status is Page.State.Ready }) return false
        chapter.state = ReaderChapter.State.Loaded(freshPages.toReaderPages().onEach { it.chapter = chapter })
        onPagesReplaced()
        return true
    }

    /**
     * Data class used to keep ordering of pages in order to maintain priority.
     */
    private class PriorityPage(
        val page: ReaderPage,
        val priority: Int,
    ) : Comparable<PriorityPage> {
        companion object {
            private val idGenerator = AtomicInteger()
        }

        private val identifier = idGenerator.incrementAndGet()

        override fun compareTo(other: PriorityPage): Int {
            val p = other.priority.compareTo(priority)
            return if (p != 0) p else identifier.compareTo(other.identifier)
        }
    }

    /** Takes an image that was cut short out of the cache, so that retrying downloads it again. */
    private fun removeIfBroken(imageUrl: String): Boolean {
        val isBroken = chapterCache.getImageFile(imageUrl).source().buffer().use { it.isBrokenHeif() }
        if (isBroken) chapterCache.removeImageFromCache(imageUrl)
        return isBroken
    }

    /**
     * Loads the page, retrieving the image URL and downloading the image if necessary.
     * Downloaded images are stored in the chapter cache.
     *
     * @param page the page whose source image has to be downloaded.
     */
    private suspend fun _loadPage(page: ReaderPage) {
        try {
            if (page.imageUrl.isNullOrEmpty()) {
                page.status = Page.State.LoadPage
                page.imageUrl = source.getImageUrl(page)
            }
            val imageUrl = page.imageUrl!!

            if (!chapterCache.isImageInCache(imageUrl) || removeIfBroken(imageUrl)) {
                page.status = Page.State.DownloadImage
                val imageResponse = source.getImage(page)
                chapterCache.putImageToCache(imageUrl, imageResponse)
                if (removeIfBroken(imageUrl)) throw IOException("The source sent an incomplete image")
            }

            page.stream = { chapterCache.getImageFile(imageUrl).inputStream() }
            page.status = Page.State.Ready
        } catch (e: Throwable) {
            page.status = Page.State.Error
            if (e is CancellationException) {
                throw e
            }
            Logger.w(e) { "Could not load page ${page.number}" }
        }
    }
}
