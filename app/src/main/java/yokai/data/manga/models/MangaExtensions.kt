package yokai.data.manga.models

import eu.kanade.tachiyomi.source.model.SManga
import yokai.domain.manga.models.Manga

fun Manga.copyFrom(other: SManga): Manga {
    val author = other.author ?: author
    val artist = other.artist ?: artist
    val description = other.description ?: description
    val genres = if (other.genre != null) other.getGenres() else genres
    val thumbnailUrl = other.thumbnail_url ?: thumbnailUrl
    return this.copy(
        author = author,
        artist = artist,
        description = description,
        genres = genres,
        thumbnailUrl = thumbnailUrl,
    )
}
