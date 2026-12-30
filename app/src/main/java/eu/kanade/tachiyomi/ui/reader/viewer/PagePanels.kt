package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import androidx.core.graphics.scale
import eu.kanade.tachiyomi.util.system.ImageUtil
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt
import okio.buffer
import okio.source

/** Finds the panels in a page's image, for the reader. */
object PagePanels {
    private const val DETECT_SIZE = 700

    /**
     * The panels in reading order, as fractions of the page. [cropBorders] has to be what the page is shown with, as
     * it changes where they are.
     */
    fun find(
        image: () -> InputStream,
        cropBorders: Boolean,
        rightToLeft: Boolean,
        spread: Boolean,
        rightPageFirst: Boolean,
    ): List<RectF> {
        val decoder = image().source().buffer().use { ImageUtil.newDecoder(it, cropBorders) } ?: return emptyList()
        val decoded = try {
            var sample = 1
            while (max(decoder.width, decoder.height) / (sample * 2) >= DETECT_SIZE) sample *= 2
            decoder.decode(sampleSize = sample) ?: return emptyList()
        } finally {
            decoder.recycle()
        }
        val bitmap = shrink(decoded)
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()
        for (i in pixels.indices) {
            val color = pixels[i]
            pixels[i] = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
        }
        return PanelDetector.detect(pixels, width, height, rightToLeft, spread, rightPageFirst).map {
            RectF(it.left / width.toFloat(), it.top / height.toFloat(), it.right / width.toFloat(), it.bottom / height.toFloat())
        }
    }

    private fun shrink(bitmap: Bitmap): Bitmap {
        val factor = DETECT_SIZE / max(bitmap.width, bitmap.height).toFloat()
        if (factor >= 1f) return bitmap
        val small = bitmap.scale((bitmap.width * factor).roundToInt().coerceAtLeast(1), (bitmap.height * factor).roundToInt().coerceAtLeast(1))
        if (small !== bitmap) bitmap.recycle()
        return small
    }
}
