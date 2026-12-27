package eu.kanade.tachiyomi.ui.reader

import android.R as AR
import android.content.ClipData
import android.content.Intent
import androidx.core.net.toFile
import com.hippo.unifile.UniFile
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.base.MaterialMenuSheet
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.pager.PagerViewer
import eu.kanade.tachiyomi.ui.reader.viewer.pager.R2LPagerViewer
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.ThemeUtil
import eu.kanade.tachiyomi.util.system.isLTR
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.view.collapse
import eu.kanade.tachiyomi.util.view.isExpanded
import eu.kanade.tachiyomi.util.view.setMessage
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import uy.kohesive.injekt.injectLazy
import yokai.i18n.MR
import yokai.util.lang.getString

/** The menu for a page in the reader: making it a favourite, sharing it, saving it or using it as the cover. */
class ReaderPageMenu(private val activity: ReaderActivity) {
    private val preferences: PreferencesHelper by injectLazy()
    private val viewModel get() = activity.viewModel

    /**
     * Shows what can be done with [page], or with it and [extraPage] when two are shown.
     */
    fun show(page: ReaderPage, extraPage: ReaderPage? = null) {
        val items = if (extraPage != null) {
            listOf(
                favouriteItem(9, extraPage, MR.strings.add_second_favourite_page, MR.strings.remove_second_favourite_page),
                favouriteItem(8, page, MR.strings.add_first_favourite_page, MR.strings.remove_first_favourite_page),
                MaterialMenuSheet.MenuSheetItem(
                    3,
                    R.drawable.ic_outline_share_24dp,
                    MR.strings.share_second_page,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    4,
                    R.drawable.ic_outline_save_24dp,
                    MR.strings.save_second_page,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    5,
                    R.drawable.ic_outline_photo_24dp,
                    MR.strings.set_second_page_as_cover,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    0,
                    R.drawable.ic_share_24dp,
                    MR.strings.share_first_page,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    1,
                    R.drawable.ic_save_24dp,
                    MR.strings.save_first_page,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    2,
                    R.drawable.ic_photo_24dp,
                    MR.strings.set_first_page_as_cover,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    6,
                    R.drawable.ic_share_all_outline_24dp,
                    MR.strings.share_combined_pages,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    7,
                    R.drawable.ic_save_all_outline_24dp,
                    MR.strings.save_combined_pages,
                ),
            )
        } else {
            listOf(
                favouriteItem(8, page, MR.strings.add_favourite_page, MR.strings.remove_favourite_page),
                MaterialMenuSheet.MenuSheetItem(
                    0,
                    R.drawable.ic_share_24dp,
                    MR.strings.share,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    1,
                    R.drawable.ic_save_24dp,
                    MR.strings.save,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    2,
                    R.drawable.ic_photo_24dp,
                    MR.strings.set_as_cover,
                ),
            )
        }
        MaterialMenuSheet(activity, items) { _, item ->
            when (item) {
                0 -> viewModel.shareImage(page)
                1 -> viewModel.saveImage(page)
                2 -> showSetCoverPrompt(page)
                3 -> extraPage?.let { viewModel.shareImage(it) }
                4 -> extraPage?.let { viewModel.saveImage(it) }
                5 -> extraPage?.let { showSetCoverPrompt(it) }
                8 -> viewModel.toggleFavourite(page)
                9 -> extraPage?.let { viewModel.toggleFavourite(it) }
                6, 7 -> extraPage?.let { secondPage ->
                    (activity.viewer as? PagerViewer)?.let { viewer ->
                        val isLTR = (viewer !is R2LPagerViewer).xor(viewer.config.invertDoublePages)
                        val bg = ThemeUtil.readerBackgroundColor(viewer.config.readerTheme)
                        if (item == 6) {
                            viewModel.shareImages(page, secondPage, isLTR, bg)
                        } else {
                            viewModel.saveImages(page, secondPage, isLTR, bg)
                        }
                    }
                }
            }
            true
        }.show()
        if (activity.binding.chaptersSheet.root.sheetBehavior.isExpanded()) {
            activity.binding.chaptersSheet.root.sheetBehavior?.collapse()
        }
    }

    private fun favouriteItem(id: Int, page: ReaderPage, add: StringResource, remove: StringResource): MaterialMenuSheet.MenuSheetItem {
        val isFavourite = viewModel.favouriteOf(page) != null
        return MaterialMenuSheet.MenuSheetItem(
            id,
            if (isFavourite) R.drawable.ic_heart_24dp else R.drawable.ic_heart_outline_24dp,
            if (isFavourite) remove else add,
        )
    }

    private fun showSetCoverPrompt(page: ReaderPage) {
        if (page.status !is Page.State.Ready) return

        activity.materialAlertDialog()
            .setMessage(MR.strings.use_image_as_cover)
            .setPositiveButton(AR.string.ok) { _, _ ->
                viewModel.setAsCover(page)
            }
            .setNegativeButton(AR.string.cancel, null)
            .show()
    }

    /**
     * Called from the view model when a page is ready to be shared. It shows Android's default
     * sharing tool.
     */
    fun share(file: UniFile, page: ReaderPage, secondPage: ReaderPage? = null) {
        val manga = viewModel.manga ?: return
        val chapter = page.chapter.chapter

        val decimalFormat =
            DecimalFormat("#.###", DecimalFormatSymbols().apply { decimalSeparator = '.' })

        val pageNumber = if (secondPage != null) {
            activity.getString(MR.strings.pages_, if (activity.resources.isLTR) "${page.number}-${page.number + 1}" else "${page.number + 1}-${page.number}")
        } else {
            activity.getString(MR.strings.page_, page.number)
        }
        val text = "${manga.title}: ${if (chapter.isRecognizedNumber) {
            activity.getString(MR.strings.chapter_, decimalFormat.format(chapter.chapter_number))
        } else {
            chapter.preferredChapterName(activity, manga, preferences)
        }
        }, $pageNumber"

        val stream = file.uri.toFile().getUriCompat(activity)
        val intent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_STREAM, stream)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            clipData = ClipData.newRawUri(null, stream)
            type = "image/*"
        }
        activity.startActivity(Intent.createChooser(intent, activity.getString(MR.strings.share)))
    }
}
