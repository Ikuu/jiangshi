package yokai.domain.stats

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.domain.manga.models.Manga

/** One candidate per series, always the next unread entry in reading order. */
data class ReadingSuggestion(
    val manga: Manga,
    val chapter: Chapter,
    val duration: Long,
    val lastRead: Long,
) {
    companion object {
        fun forMinutes(choices: List<ReadingSuggestion>, minutes: Int): List<ReadingSuggestion> =
            choices.filter { it.duration in 1..minutes * 60_000L }
                .sortedWith(
                    compareByDescending<ReadingSuggestion> { it.chapter.last_page_read > 0 }
                        .thenByDescending { it.lastRead }
                        .thenByDescending { it.duration }
                        .thenBy { it.manga.title },
                )
                .take(3)
    }
}
