package eu.kanade.tachiyomi.ui.reader

import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import android.view.WindowManager
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.coil.TachiyomiImageDecoder
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.preference.changesIn
import eu.kanade.tachiyomi.ui.reader.viewer.pager.PagerViewer
import eu.kanade.tachiyomi.util.system.ThemeUtil
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.system.rootWindowInsetsCompat
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import uy.kohesive.injekt.injectLazy
import yokai.domain.base.BasePreferences
import yokai.domain.ui.settings.ReaderPreferences

/** Follows the reader's settings and applies them to [activity] as they change. */
class ReaderConfig(private val activity: ReaderActivity) {
    private val preferences: PreferencesHelper by injectLazy()
    private val readerPreferences: ReaderPreferences by injectLazy()
    private val basePreferences: BasePreferences by injectLazy()
    private val binding = activity.binding
    private val window = activity.window
    private val scope = activity.lifecycleScope

    var showNewChapter = false

    /**
     * Initializes the reader subscriptions.
     */
    init {
        preferences.readerTheme().changesIn(scope) { theme ->
                binding.viewerContainer.setBackgroundColor(
                    ThemeUtil.readerBackgroundColor(
                        theme,
                        activity.getResourceColor(R.attr.background),
                    )
                )
            }

        preferences.defaultOrientationType().changes()
            .drop(1)
            .onEach {
                delay(250)
                activity.setOrientation(activity.viewModel.getMangaOrientationType())
            }
            .launchIn(scope)

        preferences.showPageNumber().changesIn(scope) { setPageNumberVisibility(it) }

        readerPreferences.cutoutShort().changesIn(scope) { activity.setCutoutMode() }

        readerPreferences.landscapeCutoutBehavior().changes()
            .drop(1)
            .onEach { activity.setCutoutMode() }
            .launchIn(scope)

        basePreferences.displayProfile().changesIn(scope) { setDisplayProfile(it) }

        preferences.fullscreen().changesIn(scope) { setFullscreen(it) }

        preferences.keepScreenOn().changesIn(scope) { setKeepScreenOn(it) }

        preferences.customBrightness().changesIn(scope) { setCustomBrightness(it) }

        preferences.colorFilter().changesIn(scope) { setColorFilter(it) }

        preferences.colorFilterMode().changesIn(scope) {
            setColorFilter(preferences.colorFilter().get())
        }

        merge(preferences.grayscale().changes(), preferences.invertedColors().changes())
            .onEach { setLayerPaint(preferences.grayscale().get(), preferences.invertedColors().get()) }
            .launchIn(scope)

        preferences.alwaysShowChapterTransition().changesIn(scope) {
            showNewChapter = it
        }

        preferences.pageLayout().changesIn(scope) { activity.setBottomNavButtons(it) }

        preferences.automaticSplitsPage().changes()
            .drop(1)
            .onEach {
                val isPaused = !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                if (isPaused) {
                    (activity.viewer as? PagerViewer)?.config?.let { config ->
                        activity.reloadChapters(config.doublePages, true)
                    }
                }
            }
            .launchIn(scope)

        preferences.readerBottomButtons().changesIn(scope) { activity.updateBottomShortcuts() }
    }

    /**
     * Sets the visibility of the bottom page indicator according to [visible].
     */
    private fun setPageNumberVisibility(visible: Boolean) {
        binding.pageNumber.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    /**
     * Sets the display profile to [path].
     */
    private fun setDisplayProfile(path: String) {
        val file = UniFile.fromUri(activity.baseContext, path.toUri())
        if (file != null && file.exists()) {
            val inputStream = file.openInputStream()
            val outputStream = ByteArrayOutputStream()
            inputStream.use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                }
            }
            val data = outputStream.toByteArray()
            SubsamplingScaleImageView.setDisplayProfile(data)
            TachiyomiImageDecoder.displayProfile = data
        }
    }

    /**
     * Sets the fullscreen reading mode (immersive) according to [enabled].
     */
    private fun setFullscreen(enabled: Boolean) {
        WindowCompat.setDecorFitsSystemWindows(window, !enabled || activity.isSplitScreen)
        activity.wic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        binding.root.rootWindowInsetsCompat?.let { activity.setNavColor(it) }
    }

    /**
     * Sets the keep screen on mode according to [enabled].
     */
    private fun setKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * Sets the custom brightness overlay according to [enabled].
     */
    private fun setCustomBrightness(enabled: Boolean) {
        if (enabled) {
            preferences.customBrightnessValue().changes()
                .sample(100)
                .onEach { setCustomBrightnessValue(it) }
                .launchIn(scope)
        } else {
            setCustomBrightnessValue(0)
        }
    }

    /**
     * Sets the color filter overlay according to [enabled].
     */
    private fun setColorFilter(enabled: Boolean) {
        if (enabled) {
            preferences.colorFilterValue().changes()
                .sample(100)
                .onEach { setColorFilterValue(it) }
                .launchIn(scope)
        } else {
            binding.colorOverlay.isVisible = false
        }
    }

    private fun getCombinedPaint(grayscale: Boolean, invertedColors: Boolean): Paint {
        return Paint().apply {
            colorFilter = ColorMatrixColorFilter(
                ColorMatrix().apply {
                    if (grayscale) {
                        setSaturation(0f)
                    }
                    if (invertedColors) {
                        postConcat(
                            ColorMatrix(
                                floatArrayOf(
                                    -1f, 0f, 0f, 0f, 255f,
                                    0f, -1f, 0f, 0f, 255f,
                                    0f, 0f, -1f, 0f, 255f,
                                    0f, 0f, 0f, 1f, 0f,
                                ),
                            ),
                        )
                    }
                },
            )
        }
    }

    /**
     * Sets the brightness of the screen. Range is [-75, 100].
     * From -75 to -1 a semi-transparent black view is overlaid with the minimum brightness.
     * From 1 to 100 it sets that value as brightness.
     * 0 sets system brightness and hides the overlay.
     */
    private fun setCustomBrightnessValue(value: Int) {
        // Calculate and set reader brightness.
        val readerBrightness = when {
            value > 0 -> {
                value / 100f
            }
            value < 0 -> {
                0.01f
            }
            else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }

        window.attributes = window.attributes.apply { screenBrightness = readerBrightness }

        // Set black overlay visibility.
        if (value < 0) {
            binding.brightnessOverlay.isVisible = true
            val alpha = (abs(value) * 2.56).toInt()
            binding.brightnessOverlay.setBackgroundColor(Color.argb(alpha, 0, 0, 0))
        } else {
            binding.brightnessOverlay.isVisible = false
        }
    }

    /**
     * Sets the color filter [value].
     */
    private fun setColorFilterValue(value: Int) {
        binding.colorOverlay.isVisible = true
        binding.colorOverlay.setFilterColor(value, preferences.colorFilterMode().get())
    }

    private fun setLayerPaint(grayscale: Boolean, invertedColors: Boolean) {
        val paint = if (grayscale || invertedColors) getCombinedPaint(grayscale, invertedColors) else null
        binding.viewerContainer.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }
}
