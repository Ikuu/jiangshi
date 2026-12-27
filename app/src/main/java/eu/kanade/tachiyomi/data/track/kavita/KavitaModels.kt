package eu.kanade.tachiyomi.data.track.kavita

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import dev.icerock.moko.resources.StringResource
import kotlinx.serialization.Serializable
import yokai.i18n.MR

@Serializable
data class SeriesDto(
    val id: Int,
    val name: String,
    val originalName: String = "",
    val thumbnail_url: String? = "",
    val localizedName: String? = "",
    val sortName: String? = "",
    val pages: Int,
    val coverImageLocked: Boolean = true,
    val pagesRead: Int,
    val userRating: Int? = 0,
    val userReview: String? = "",
    val format: Int,
    val created: String? = "",
    val libraryId: Int,
    val libraryName: String? = "",
) {
    fun toTrack(): TrackSearch = TrackSearch.create(TrackManager.KAVITA).also {
        it.title = name
        it.summary = ""
    }
}

@Serializable
data class VolumeDto(
    val id: Int,
    val number: Int = 0,
    val minNumber: Float? = null,
    val name: String,
    val pages: Int,
    val pagesRead: Int,
    val lastModified: String,
    val created: String,
    val seriesId: Int,
    val chapters: List<ChapterDto> = emptyList(),
)

@Serializable
data class ChapterDto(
    val id: Int? = -1,
    val range: String? = "",
    val number: String? = "-1",
    val minNumber: Float? = null,
    val pages: Int? = 0,
    val isSpecial: Boolean? = false,
    val title: String? = "",
    val pagesRead: Int? = 0,
    val coverImageLocked: Boolean? = false,
    val volumeId: Int? = -1,
    val created: String? = "",
)

@Serializable
data class MarkChaptersReadDto(
    val seriesId: Int,
    val volumeIds: List<Int>,
    val chapterIds: List<Int>,
)

@Serializable
data class ProgressDto(
    val volumeId: Int,
    val chapterId: Int,
    val pageNum: Int,
    val seriesId: Int,
    val libraryId: Int,
)

/** Kavita's "Pagination" response header */
@Serializable
data class PaginationDto(
    val currentPage: Int = 0,
    val totalPages: Int = 0,
)

@Serializable
data class LibraryDto(
    val id: Int,
    val type: Int,
)

@Serializable
data class ReadingListDto(
    val id: Int,
    val title: String,
    val summary: String? = null,
    val itemCount: Int = 0,
)

/** A chapter on a reading list. Kavita lists them with [order] starting at 0. */
@Serializable
data class ReadingListItemDto(
    val order: Int,
    val chapterId: Int,
    val seriesId: Int,
    val seriesName: String? = null,
    val seriesFormat: Int = 0,
    val pagesRead: Int = 0,
    val pagesTotal: Int = 0,
    /** Made by the server, such as "Issue #36" */
    val title: String? = null,
    val chapterTitleName: String? = null,
) {
    val isRead get() = pagesTotal > 0 && pagesRead >= pagesTotal
}

/** A bookmarked page. [page] counts from 0, and [series] is only there when listing them. */
@Serializable
data class BookmarkDto(
    val id: Int = 0,
    val page: Int,
    val volumeId: Int,
    val seriesId: Int,
    val chapterId: Int,
    val imageOffset: Int = 0,
    val series: SeriesDto? = null,
    val chapterTitle: String? = null,
)

/** What the manga details screen needs from the server to show volumes and the series type */
data class KavitaSeriesLayout(
    val libraryType: Int?,
    val isComic: Boolean,
    /** Keyed by Kavita chapter ID */
    val chapters: Map<Int, KavitaChapterInfo>,
) {
    /**
     * Brings what's been read on the server into [chapters]: ones finished there are marked read, and ones
     * partly read there pick up at the page reached. Progress only moves forward, so marking unread stays a
     * choice made in the app, and chapters in [waiting], with marks still to be sent, are left alone.
     * Returns the chapters it changed.
     */
    fun <T : Chapter> applyProgress(chapters: List<T>, waiting: Set<Int>): List<T> = chapters.filter { chapter ->
        val id = KavitaApi.chapterId(chapter.url) ?: return@filter false
        if (id in waiting) return@filter false
        val info = this.chapters[id] ?: return@filter false
        if (chapter.read || info.pages <= 0 || info.pagesRead <= 0) return@filter false
        if (info.pagesRead >= info.pages) {
            chapter.read = true
        } else if (info.pagesRead > chapter.last_page_read) {
            chapter.last_page_read = info.pagesRead
            chapter.pages_left = info.pages - info.pagesRead
        } else {
            return@filter false
        }
        true
    }
}

/**
 * The series Kavita relates to a series, set on the server by hand or from its metadata. Sequels and
 * prequels go both ways, so a series lists the one it follows as a prequel.
 */
@Serializable
data class RelatedSeriesDto(
    val prequels: List<SeriesDto> = emptyList(),
    val sequels: List<SeriesDto> = emptyList(),
    val parent: List<SeriesDto> = emptyList(),
    val spinOffs: List<SeriesDto> = emptyList(),
    val sideStories: List<SeriesDto> = emptyList(),
    val adaptations: List<SeriesDto> = emptyList(),
    val alternativeSettings: List<SeriesDto> = emptyList(),
    val alternativeVersions: List<SeriesDto> = emptyList(),
    val editions: List<SeriesDto> = emptyList(),
    val annuals: List<SeriesDto> = emptyList(),
    val contains: List<SeriesDto> = emptyList(),
    val characters: List<SeriesDto> = emptyList(),
    val cameos: List<SeriesDto> = emptyList(),
    val doujinshis: List<SeriesDto> = emptyList(),
    val others: List<SeriesDto> = emptyList(),
) {
    /** Each kind of relation with its series, in the order they're listed. */
    fun byKind(): List<Pair<KavitaRelation, List<SeriesDto>>> = listOf(
        KavitaRelation.Prequel to prequels,
        KavitaRelation.Sequel to sequels,
        KavitaRelation.Parent to parent,
        KavitaRelation.SpinOff to spinOffs,
        KavitaRelation.SideStory to sideStories,
        KavitaRelation.Adaptation to adaptations,
        KavitaRelation.AlternativeSetting to alternativeSettings,
        KavitaRelation.AlternativeVersion to alternativeVersions,
        KavitaRelation.Edition to editions,
        KavitaRelation.Annual to annuals,
        KavitaRelation.Contains to contains,
        KavitaRelation.Character to characters,
        KavitaRelation.Cameo to cameos,
        KavitaRelation.Doujinshi to doujinshis,
        KavitaRelation.Other to others,
    )
}

enum class KavitaRelation(val label: StringResource) {
    Prequel(MR.strings.relation_prequel),
    Sequel(MR.strings.relation_sequel),
    Parent(MR.strings.relation_parent),
    SpinOff(MR.strings.relation_spin_off),
    SideStory(MR.strings.relation_side_story),
    Adaptation(MR.strings.relation_adaptation),
    AlternativeSetting(MR.strings.relation_alternative_setting),
    AlternativeVersion(MR.strings.relation_alternative_version),
    Edition(MR.strings.relation_edition),
    Annual(MR.strings.relation_annual),
    Contains(MR.strings.relation_contains),
    Character(MR.strings.relation_character),
    Cameo(MR.strings.relation_cameo),
    Doujinshi(MR.strings.relation_doujinshi),
    Other(MR.strings.relation_other),
}

data class KavitaChapterInfo(
    /** Null for loose chapters and specials */
    val volume: Float?,
    /** Null for whole volumes and specials */
    val number: Float?,
    val pages: Int,
    /** The page the user is on in Kavita, or [pages] once it's finished */
    val pagesRead: Int,
    val type: KavitaEntryType,
)

enum class KavitaEntryType { Volume, Chapter, Issue, Special }

@Serializable
data class AuthenticationDto(
    val username: String,
    val token: String,
    val apiKey: String,
)
