package eu.kanade.tachiyomi.data.backup.restore.restorers

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.History

internal fun chaptersForRestore(mangaId: Long, existing: List<Chapter>, incoming: List<Chapter>): List<Chapter> {
    val local = existing.filter { it.manga_id == mangaId }.groupBy { it.url }
    return incoming.groupBy { it.url }.mapNotNull { (url, copies) ->
        val matches = local[url].orEmpty()
        if (matches.size > 1) {
            Logger.w { "Skipping ambiguous chapter in series $mangaId" }
            return@mapNotNull null
        }
        val chapter = copies.first()
        chapter.manga_id = mangaId
        copies.drop(1).forEach { chapter.mergeLocalProgress(it) }
        chapter.id = null
        matches.singleOrNull()?.let { chapter.mergeLocalProgress(it) }
        chapter
    }
}

internal fun historyForRestore(mangaId: Long, existing: List<Chapter>, history: List<BackupHistory>): List<History> {
    val chapters = existing.filter { it.manga_id == mangaId }.groupBy { it.url }
    return history.mapNotNull { entry ->
        val chapter = chapters[entry.url]?.singleOrNull() ?: return@mapNotNull null
        History.create(chapter).apply {
            last_read = entry.lastRead
            time_read = entry.readDuration
        }
    }
}

/** Completion wins. For equal completion states keep the furthest page and its matching remaining count. */
private fun Chapter.mergeLocalProgress(local: Chapter) {
    id = local.id
    if ((local.read && !read) || (local.read == read && local.last_page_read >= last_page_read)) {
        last_page_read = local.last_page_read
        pages_left = local.pages_left
    }
    read = read || local.read
    bookmark = bookmark || local.bookmark
}
