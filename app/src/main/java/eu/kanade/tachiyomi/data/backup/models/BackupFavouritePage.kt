package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.tachiyomi.data.favourites.FavouritePage
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/** A favourite page without its image, which would make backups large. */
@Serializable
data class BackupFavouritePage(
    @ProtoNumber(1) val source: Long,
    @ProtoNumber(2) val mangaUrl: String,
    @ProtoNumber(3) val mangaTitle: String,
    @ProtoNumber(4) val chapterUrl: String,
    @ProtoNumber(5) val chapterName: String,
    @ProtoNumber(6) val page: Int = 0,
    @ProtoNumber(7) val createdAt: Long = 0,
) {
    fun toFavouritePage() = FavouritePage(source, mangaUrl, mangaTitle, chapterUrl, chapterName, page, createdAt)

    companion object {
        fun from(page: FavouritePage) = BackupFavouritePage(
            page.source, page.mangaUrl, page.mangaTitle, page.chapterUrl, page.chapterName, page.page, page.createdAt,
        )
    }
}
