package eu.kanade.tachiyomi.ui.manga

import android.content.DialogInterface
import eu.kanade.tachiyomi.data.track.LinkedSeries
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.setTextInput
import eu.kanade.tachiyomi.util.system.withIOContext
import eu.kanade.tachiyomi.util.view.setMessage
import eu.kanade.tachiyomi.util.view.setNegativeButton
import eu.kanade.tachiyomi.util.view.setNeutralButton
import eu.kanade.tachiyomi.util.view.setPositiveButton
import eu.kanade.tachiyomi.util.view.setTitle
import eu.kanade.tachiyomi.util.view.snack
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import yokai.i18n.MR
import yokai.util.lang.getString

/** The dialogs for linking a series with its copy on the other server, and for opening or unlinking it. */
class LinkedSeriesDialogs(
    private val controller: MangaDetailsController,
    private val presenter: MangaDetailsPresenter,
) {
    /**
     * Shows the series this one is linked with on the other server, with a way to open or unlink it, or
     * offers series from the other server to link with, closest titles first.
     */
    fun show() {
        val activity = controller.activity ?: return
        val server = presenter.otherServerName(activity)
        controller.viewScope.launchUI {
            val linked = withIOContext { presenter.linkedSeries() }
            if (linked != null) {
                activity.materialAlertDialog()
                    .setTitle(MR.strings.linked_series)
                    .setMessage(activity.getString(MR.strings.linked_series_info, linked.title, server))
                    .setPositiveButton(MR.strings.open) { _, _ ->
                        controller.router.pushController(MangaDetailsController(linked).withFadeTransaction())
                    }
                    .setNeutralButton(MR.strings.unlink) { _, _ -> presenter.unlinkSeries() }
                    .setNegativeButton(MR.strings.close, null)
                    .show()
                return@launchUI
            }
            showLinkCandidates(presenter.manga.title, server)
        }
    }

    /**
     * Lists series from [server] to link with, ones in the library and ones found searching it for [query],
     * with a way to search again for a different title.
     */
    private fun showLinkCandidates(query: String, server: String) {
        val activity = controller.activity ?: return
        controller.viewScope.launchUI {
            controller.view?.snack(activity.getString(MR.strings.link_series_searching, server))
            val candidates = withIOContext { presenter.linkCandidates(query) }
            val searchAgain = DialogInterface.OnClickListener { _, _ -> askLinkSearch(query, server) }
            if (candidates.isEmpty()) {
                activity.materialAlertDialog()
                    .setTitle(activity.getString(MR.strings.link_with_server_series, server))
                    .setMessage(activity.getString(MR.strings.link_series_none, server, query))
                    .setPositiveButton(MR.strings.search, searchAgain)
                    .setNegativeButton(MR.strings.close, null)
                    .show()
                return@launchUI
            }
            val titles = candidates.map {
                if (it.inLibrary) {
                    activity.getString(MR.strings.link_series_in_library, it.title)
                } else {
                    activity.getString(MR.strings.link_series_on_server, it.title, server)
                }
            }
            activity.materialAlertDialog()
                .setTitle(activity.getString(MR.strings.link_with_server_series, server))
                .setItems(titles.toTypedArray()) { _, which -> confirmLink(candidates[which], server) }
                .setNeutralButton(MR.strings.search, searchAgain)
                .setNegativeButton(MR.strings.cancel, null)
                .show()
        }
    }

    /** Asks for a title to search [server] for, for when the series goes by another name there. */
    private fun askLinkSearch(query: String, server: String) {
        val activity = controller.activity ?: return
        var text = query
        activity.materialAlertDialog()
            .setTitle(activity.getString(MR.strings.link_series_search_title, server))
            .setTextInput(prefill = query) { text = it }
            .setPositiveButton(MR.strings.search) { _, _ ->
                text.trim().takeIf { it.isNotEmpty() }?.let { showLinkCandidates(it, server) }
            }
            .setNegativeButton(MR.strings.cancel, null)
            .show()
    }

    /** Linking marks chapters read on both servers, so it's checked first. */
    private fun confirmLink(candidate: LinkedSeries.Candidate, server: String) {
        val activity = controller.activity ?: return
        activity.materialAlertDialog()
            .setTitle(activity.getString(MR.strings.link_series_confirm_title, candidate.title))
            .setMessage(activity.getString(MR.strings.link_series_confirm_body, server))
            .setPositiveButton(MR.strings.link) { _, _ -> presenter.linkSeries(candidate) }
            .setNegativeButton(MR.strings.cancel, null)
            .show()
    }
}
