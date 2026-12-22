package eu.kanade.tachiyomi.ui.manga

import android.content.DialogInterface
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.base.MaterialMenuSheet
import eu.kanade.tachiyomi.ui.manga.chapter.VolumeHeaderItem
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.withIOContext
import eu.kanade.tachiyomi.util.view.setNegativeButton
import eu.kanade.tachiyomi.util.view.setPositiveButton
import eu.kanade.tachiyomi.util.view.setTitle
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import yokai.domain.stats.SeriesReadingDay
import yokai.i18n.MR
import yokai.presentation.manga.components.RelatedSeriesGrid
import yokai.presentation.stats.formatReadTime
import yokai.presentation.theme.YokaiTheme
import yokai.util.lang.getString

/** What opens over a series page: its reading history, related series and the menu for a volume. */
class SeriesDialogs(
    private val controller: MangaDetailsController,
    private val presenter: MangaDetailsPresenter,
) {
    /** Each day this series was read, newest first, with how long and which chapters. */
    fun showReadingHistory() {
        val activity = controller.activity ?: return
        val days = SeriesReadingDay.from(presenter.readingSessions, ZoneId.systemDefault())
        if (days.isEmpty()) return
        val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
        val chaptersByUrl = presenter.allChapters.associateBy { it.url }
        val rows = days.map { day ->
            val names = day.chapters.map { session ->
                chaptersByUrl[session.chapterUrl]?.let { presenter.numberedName(activity, it.chapter, presenter.isComic()) }
                    ?: "#${numberFormat.format(session.chapterNumber)}"
            }
            val chapters = names.take(HISTORY_CHAPTER_NAMES).joinToString(", ") +
                if (names.size > HISTORY_CHAPTER_NAMES) {
                    " " + activity.getString(MR.strings.reading_history_more, names.size - HISTORY_CHAPTER_NAMES)
                } else {
                    ""
                }
            val details = listOfNotNull(
                chapters,
                day.finishedChapterUrls.size.takeIf { it > 0 }?.let { activity.getString(MR.plurals.reading_history_finished, it, it) },
                activity.getString(MR.plurals.pages_plural, day.pagesRead, day.pagesRead),
            ).joinToString(" · ")
            activity.getString(MR.strings.reading_history_day, dateFormat.format(day.date), activity.formatReadTime(day.time)) +
                "\n" + details
        }
        activity.materialAlertDialog()
            .setTitle(activity.getString(MR.strings.reading_history))
            .setItems(rows.toTypedArray(), null)
            .setPositiveButton(MR.strings.close, null)
            .show()
    }

    /**
     * Shows the series Kavita relates to this one, such as its sequels and prequels, as covers grouped by how
     * they're related, and opens the one tapped.
     */
    fun showRelatedSeries() {
        val activity = controller.activity ?: return
        val related = presenter.relatedSeries
        var dialog: DialogInterface? = null
        val content = ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity as? LifecycleOwner)
            setViewTreeSavedStateRegistryOwner(activity as? SavedStateRegistryOwner)
            setContent {
                YokaiTheme {
                    RelatedSeriesGrid(
                        related = related,
                        onOpen = { series ->
                            dialog?.dismiss()
                            controller.viewScope.launchUI {
                                val manga = withIOContext { presenter.seriesFor(series) }
                                controller.router.pushController(MangaDetailsController(manga).withFadeTransaction())
                            }
                        },
                    )
                }
            }
        }
        dialog = activity.materialAlertDialog()
            .setTitle(MR.strings.related_series)
            .setView(content)
            .setNegativeButton(MR.strings.close, null)
            .show()
    }

    fun showVolumeMenu(header: VolumeHeaderItem) {
        val activity = controller.activity ?: return
        val chapters = header.chapters
        val notDownloaded = chapters.filter { it.status in listOf(Download.State.NOT_DOWNLOADED, Download.State.ERROR) }
        val downloaded = chapters.filter { it.status != Download.State.NOT_DOWNLOADED }
        val items = mutableListOf<MaterialMenuSheet.MenuSheetItem>()
        if (notDownloaded.isNotEmpty() && !presenter.manga.isLocal()) {
            items.add(MaterialMenuSheet.MenuSheetItem(0, R.drawable.ic_file_download_24dp, MR.strings.download))
        }
        if (chapters.any { !it.read }) {
            items.add(MaterialMenuSheet.MenuSheetItem(1, R.drawable.ic_eye_24dp, MR.strings.mark_as_read))
        }
        if (chapters.any { it.read }) {
            items.add(MaterialMenuSheet.MenuSheetItem(2, R.drawable.ic_eye_off_24dp, MR.strings.mark_as_unread))
        }
        if (downloaded.isNotEmpty()) {
            items.add(MaterialMenuSheet.MenuSheetItem(3, R.drawable.ic_delete_24dp, MR.strings.remove_downloads))
        }
        val serverDownloads = chapters.mapNotNull { chapter -> presenter.serverDownload(chapter.chapter)?.let { chapter to it } }
        val notOnServer = serverDownloads.filter { (_, download) -> !download.isDownloaded && !download.isQueued }.map { it.first }
        val onServer = serverDownloads.filter { (_, download) -> download.isDownloaded || download.isQueued }.map { it.first }
        if (notOnServer.isNotEmpty()) {
            items.add(MaterialMenuSheet.MenuSheetItem(4, R.drawable.ic_cloud_24dp, MR.strings.download_on_server))
        }
        if (onServer.isNotEmpty()) {
            items.add(MaterialMenuSheet.MenuSheetItem(5, R.drawable.ic_delete_24dp, MR.strings.remove_from_server))
        }
        MaterialMenuSheet(activity, items, header.name(activity)) { _, itemPos ->
            when (itemPos) {
                0 -> controller.downloadChapters(notDownloaded)
                1 -> controller.markAsRead(chapters)
                2 -> controller.markAsUnread(chapters)
                3 -> controller.massDeleteChapters(downloaded, false)
                4 -> presenter.downloadOnServer(notOnServer)
                5 -> presenter.removeFromServer(onServer)
            }
            if (itemPos == 1 || itemPos == 2) presenter.fetchChapters(false)
            true
        }.show()
    }

    private companion object {
        /** Chapters named on each day of the reading history before the rest are counted. */
        const val HISTORY_CHAPTER_NAMES = 4
        val numberFormat = java.text.DecimalFormat("#.###")
    }
}
