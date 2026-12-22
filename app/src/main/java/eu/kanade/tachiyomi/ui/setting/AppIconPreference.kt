package eu.kanade.tachiyomi.ui.setting

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import eu.kanade.tachiyomi.R
import uy.kohesive.injekt.injectLazy
import yokai.domain.base.BasePreferences
import yokai.presentation.component.AppIconPicker
import yokai.presentation.theme.YokaiTheme

/** Shows the app icons to choose from. [onSelect] is called with one that isn't in use yet. */
class AppIconPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    Preference(context, attrs) {

    private val basePreferences: BasePreferences by injectLazy()
    var onSelect: (BasePreferences.AppIcons) -> Unit = {}

    init {
        layoutResource = R.layout.app_icon_preference
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        (holder.findViewById(R.id.app_icons) as ComposeView).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                YokaiTheme {
                    val selected by basePreferences.appIcon().changes().collectAsState(basePreferences.appIcon().get())
                    AppIconPicker(selected, onSelect = { if (it != selected) onSelect(it) })
                }
            }
        }
    }
}
