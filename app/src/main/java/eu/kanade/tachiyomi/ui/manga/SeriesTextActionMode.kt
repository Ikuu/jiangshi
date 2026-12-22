package eu.kanade.tachiyomi.ui.manga

import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import androidx.appcompat.view.ActionMode
import androidx.core.view.isVisible
import com.google.android.material.chip.Chip
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.icon
import eu.kanade.tachiyomi.ui.library.FilteredLibraryController
import eu.kanade.tachiyomi.ui.source.browse.BrowseSourceController
import eu.kanade.tachiyomi.util.view.previousController
import java.util.Locale
import yokai.i18n.MR
import yokai.util.lang.getString

/** The menu for text selected on a series page, or a tag or author tapped: copying it and searching for it. */
class SeriesTextActionMode(
    private val controller: MangaDetailsController,
    private val textView: TextView?,
    private val showCopy: Boolean = true,
    private val isTag: Boolean = false,
    private val closeMode: Boolean = true,
) : android.view.ActionMode.Callback {
    constructor(
        controller: MangaDetailsController,
        text: String,
        showCopy: Boolean = true,
        searchSource: Boolean = false,
        closeMode: Boolean = true,
    ) : this(controller, null, showCopy, searchSource, closeMode) {
        customText = text
    }

    private var customText: String? = null
    var authorText: String? = null
    var artistText: String? = null
    var isGlobalSearch: Boolean? = null
    val text: String
        get() {
            return customText ?: if (textView?.isTextSelectable == true) {
                textView.text.subSequence(textView.selectionStart, textView.selectionEnd)
                    .toString()
            } else {
                textView?.text?.toString() ?: ""
            }
        }
    override fun onCreateActionMode(mode: android.view.ActionMode?, menu: Menu?): Boolean {
        mode?.menuInflater?.inflate(
            if (isTag) R.menu.manga_details_tag else R.menu.manga_details_title,
            menu,
        )
        menu?.findItem(R.id.action_copy)?.isVisible = showCopy
        var sourceMenuItem = menu?.findItem(R.id.action_source_search)
        sourceMenuItem?.isVisible = isTag && controller.presenter.source is CatalogueSource
        val context = controller.view?.context ?: return false
        val localItem = menu?.findItem(R.id.action_local_search) ?: return true
        localItem.isVisible = controller.previousController !is FilteredLibraryController
        val library = context.getString(MR.strings.library).lowercase(Locale.getDefault())
        localItem.title = context.getString(MR.strings.search_, library)
        sourceMenuItem?.title = context.getString(MR.strings.search_, controller.presenter.source.name)
        menu.findItem(R.id.action_search_author)?.title = context.getString(
            MR.strings.search_,
            context.getString(MR.strings.author).lowercase(Locale.getDefault()),
        )
        menu.findItem(R.id.action_search_artist)?.title = context.getString(
            MR.strings.search_,
            context.getString(MR.strings.artist).lowercase(Locale.getDefault()),
        )
        if (isTag) {
            if (controller.previousController is BrowseSourceController) {
                menu.removeItem(R.id.action_source_search)
                sourceMenuItem = menu.add(0, R.id.action_source_search, 1, sourceMenuItem?.title)
                sourceMenuItem?.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            }
            sourceMenuItem?.icon = controller.presenter.source.icon()
        }
        return true
    }

    override fun onPrepareActionMode(mode: android.view.ActionMode?, menu: Menu?): Boolean {
        return false
    }

    override fun onActionItemClicked(
        mode: android.view.ActionMode?,
        item: MenuItem?,
    ): Boolean {
        when (item?.itemId) {
            R.id.action_copy -> controller.copyContentToClipboard(text, null)
            R.id.action_source_search -> controller.sourceSearch(text)
            R.id.action_global_search, R.id.action_local_search -> {
                if (authorText != null) {
                    mode?.menu?.findItem(R.id.action_copy)?.isVisible = false
                    mode?.menu?.findItem(R.id.action_local_search)?.isVisible = false
                    mode?.menu?.findItem(R.id.action_source_search)?.isVisible = false
                    mode?.menu?.findItem(R.id.action_global_search)?.isVisible = false
                    mode?.menu?.findItem(R.id.action_search_author)?.isVisible = true
                    mode?.menu?.findItem(R.id.action_search_artist)?.isVisible = true
                    isGlobalSearch = item.itemId == R.id.action_global_search
                    mode?.invalidate()
                    return true
                } else if (item.itemId == R.id.action_global_search) {
                    controller.globalSearch(text)
                } else {
                    controller.localSearch(text, isTag)
                }
            }
            R.id.action_search_artist, R.id.action_search_author -> {
                val subText =
                    (if (item.itemId == R.id.action_search_author) authorText else artistText)
                        ?: return false
                if (isGlobalSearch == true) {
                    controller.globalSearch(subText)
                } else {
                    controller.localSearch(subText, isTag)
                }
            }
            else -> return false
        }
        if (closeMode) {
            mode?.finish()
        }
        return true
    }

    override fun onDestroyActionMode(mode: android.view.ActionMode?) {
        if (showCopy) {
            controller.floatingActionMode = null
        }
        if (textView is Chip) {
            textView.isActivated = false
        }
    }
}
