package eu.kanade.tachiyomi.data.notification

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.track.SetChaptersRead
import eu.kanade.tachiyomi.domain.manga.models.Manga
import yokai.domain.chapter.interactor.GetChapter

/** Marks the chapters in a new chapters notification read, in the app and on the server they came from. */
internal class MarkNotifiedChaptersRead(
    private val getChapter: GetChapter,
    private val setChaptersRead: SetChaptersRead,
) {
    /**
     * @param onMarked called once they're read in the app, before waiting on the server. Chapters removed since the
     * notification was shown are left out.
     */
    suspend fun await(manga: Manga, chapterUrls: List<String>, onMarked: (List<Chapter>) -> Unit) {
        val chapters = chapterUrls.mapNotNull { getChapter.awaitByUrlAndMangaId(it, manga.id!!, false) }
        if (chapters.isEmpty()) return
        setChaptersRead.saveInApp(chapters, true)
        onMarked(chapters)
        setChaptersRead.sendToServers(manga, chapters, true)
    }
}
