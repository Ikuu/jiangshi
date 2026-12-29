package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.system.ImageUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import yokai.core.archive.util.archiveReader

/** One local check. List each directory once, even when the series has hundreds of downloads. */
internal class CheckDownloads(private val manager: DownloadManager, private val provider: DownloadProvider) {
    private val queue = manager.queueState.value.groupBy { it.manga.id }
    private val folders = mutableMapOf<Long, Map<String?, UniFile>>()

    suspend fun problems(manga: Manga, source: Source?, chapters: List<Chapter>, inspectFiles: Boolean): List<Chapter> {
        val queued = queue[manga.id].orEmpty()
        val failed = queued.filter { it.status == Download.State.ERROR }.map { it.chapter }
        if (!inspectFiles || source == null || manga.isLocal()) return failed
        val byName = folders.getOrPut(source.id) {
            provider.findSourceDir(source)?.listFiles().orEmpty().associateBy { it.name }
        }
        val dir = byName[provider.getMangaDirName(manga)]
        val files = dir?.listFiles().orEmpty().associateBy { it.name }
        if (files.isEmpty() && manager.getDownloadCount(manga) == 0) return failed
        val pending = queued.mapTo(mutableSetOf()) { it.chapter.id }
        return failed + chapters.filter { chapter ->
            currentCoroutineContext().ensureActive()
            if (chapter.id in pending) return@filter false
            val path = provider.getValidChapterDirNames(chapter).firstNotNullOfOrNull { files[it] ?: files["$it.cbz"] }
            if (path == null) manager.isChapterDownloaded(chapter, manga) else !hasPages(path)
        }
    }

    /** Inspect a page header, without decoding a whole image or extracting the archive. */
    private fun hasPages(path: UniFile): Boolean = try {
        if (path.isDirectory) {
            path.listFiles().orEmpty().any { file ->
                file.isFile && ImageUtil.findImageType { file.openInputStream() } != null
            }
        } else {
            path.archiveReader(manager.context).use { reader ->
                reader.useEntries { entries ->
                    entries.any { entry ->
                        entry.isFile && reader.getInputStream(entry.name)?.use { ImageUtil.findImageType(it) } != null
                    }
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
