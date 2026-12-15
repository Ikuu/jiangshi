package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.domain.manga.models.Manga

internal data class MangaDetailsSnapshot(
    val series: Manga,
    val exclusions: Set<String>,
    val tracks: List<Track>,
) {
    companion object {
        suspend fun load(
            existing: Manga?,
            findSeries: suspend () -> Manga?,
            exclusions: suspend () -> Set<String>,
            tracks: suspend () -> List<Track>,
        ): MangaDetailsSnapshot? {
            val series = existing ?: findSeries() ?: return null
            return MangaDetailsSnapshot(series, exclusions(), tracks())
        }
    }
}
