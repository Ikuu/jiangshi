package eu.kanade.tachiyomi.data.track.suwayomi

import eu.kanade.tachiyomi.data.database.models.Chapter

internal data class ServerProgress(val changed: List<Chapter>, val newlyRead: List<Chapter>)

/** Only newly completed chapters should ever be forwarded to the linked series. */
internal fun applyServerProgress(
    chapters: List<Chapter>,
    remote: Map<Float, List<ChapterNode>>,
    stillPending: Set<Float>,
    bookmarksPending: Set<Float>,
    serverDecidesUnread: Boolean,
    bookmarksSyncedBefore: Boolean,
): ServerProgress {
    val newlyRead = mutableListOf<Chapter>()
    val updates = chapters.mapNotNull { chapter ->
        if (chapter.chapter_number < 0f) return@mapNotNull null
        val matches = remote[chapter.chapter_number] ?: return@mapNotNull null
        val readChanged = chapter.chapter_number !in stillPending && syncReadFrom(chapter, matches, serverDecidesUnread)
        if (readChanged && chapter.read) newlyRead.add(chapter)
        val bookmarkChanged = chapter.chapter_number !in bookmarksPending &&
            syncBookmarkFrom(chapter, matches, serverDecidesUnbookmark = bookmarksSyncedBefore)
        if (readChanged || bookmarkChanged) chapter else null
    }
    return ServerProgress(updates, newlyRead)
}

/** Applies the server's read status and page to [chapter]. Returns whether it changed. */
private fun syncReadFrom(chapter: Chapter, matches: List<ChapterNode>, serverDecidesUnread: Boolean): Boolean {
    val furthestPage = matches.maxOf { it.lastPageRead }
    val pagesLeft = (matches.maxOf { it.pageCount } - furthestPage).coerceAtLeast(0)
    val isReadOnServer = matches.any { it.isRead }
    if (chapter.read) {
        if (isReadOnServer || !serverDecidesUnread) return false
        chapter.read = false
        chapter.last_page_read = furthestPage
        chapter.pages_left = pagesLeft
    } else if (isReadOnServer) {
        chapter.read = true
    } else if (furthestPage > chapter.last_page_read) {
        chapter.last_page_read = furthestPage
        chapter.pages_left = pagesLeft
    } else {
        return false
    }
    return true
}

/** Applies the server's bookmark to [chapter]. Returns whether it changed. */
private fun syncBookmarkFrom(chapter: Chapter, matches: List<ChapterNode>, serverDecidesUnbookmark: Boolean): Boolean {
    val isBookmarkedOnServer = matches.any { it.isBookmarked }
    if (chapter.bookmark == isBookmarkedOnServer) return false
    if (chapter.bookmark && !serverDecidesUnbookmark) return false
    chapter.bookmark = isBookmarkedOnServer
    return true
}
