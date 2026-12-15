package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.domain.manga.models.Manga
import eu.kanade.tachiyomi.ui.manga.chapter.ChapterItem

/** One queue snapshot per refresh, shared by filtered and unfiltered rows. */
internal class MangaChapterRows(
    private val manga: Manga,
    private val locked: Boolean,
    queue: List<Download>,
) {
    // Keep the first entry, as the previous queue.find did.
    private val downloads = queue.asReversed().associateBy { it.chapter.id }

    fun build(chapters: List<Chapter>): List<ChapterItem> = chapters.map { chapter ->
        ChapterItem(chapter, manga).apply {
            isLocked = locked
            download = downloads[chapter.id]
        }
    }

    fun markDownloaded(rows: List<ChapterItem>, manager: DownloadManager) {
        for (row in rows) {
            if (manager.isChapterDownloaded(row, manga)) row.status = Download.State.DOWNLOADED
        }
    }
}
