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
import eu.kanade.tachiyomi.util.view.setTitle
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import yokai.i18n.MR
import yokai.presentation.manga.components.RelatedSeriesGrid
import yokai.presentation.theme.YokaiTheme

/** What opens over a series page: related series and the menu for a volume. */
class SeriesDialogs(
    private val controller: MangaDetailsController,
    private val presenter: MangaDetailsPresenter,
) {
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
}
