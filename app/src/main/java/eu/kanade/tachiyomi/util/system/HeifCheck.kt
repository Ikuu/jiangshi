package eu.kanade.tachiyomi.util.system

import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8
import okio.EOFException

private val FTYP = "ftyp".encodeUtf8()
private val META = "meta".encodeUtf8()
private val MDAT = "mdat".encodeUtf8()
private val IDAT = "idat".encodeUtf8()
private val HEIF_BOXES = setOf(FTYP, META, MDAT, "moov".encodeUtf8())

/**
 * Whether this is an AVIF or HEIF image that was cut short, without consuming the source. The bundled decoder
 * doesn't catch the error libheif gives for one, which closes the app, so it must never be handed one.
 *
 * These files are a list of boxes that each start with their size and type. Data after the image that isn't a
 * known box is fine, as libheif ignores it.
 */
fun BufferedSource.isBrokenHeif(): Boolean {
    val data = peek()
    if (!data.request(12) || data.peek().apply { skip(4) }.readByteString(4) != FTYP) return false

    var hasMeta = false
    var hasImageData = false
    while (data.request(8)) {
        var size = data.readInt().toLong() and 0xFFFFFFFFL
        val type = data.readByteString(4)
        if (type == MDAT) hasImageData = true
        // The box goes on until the end of the file
        if (size == 0L) {
            if (type == META) return false
            break
        }
        try {
            var headerSize = 8L
            if (size == 1L) {
                size = data.readLong()
                headerSize = 16L
            }
            if (size < headerSize) break
            if (type == META) {
                hasMeta = true
                // Small images can be kept in here instead of in a box of their own
                if (data.readByteString(size - headerSize).indexOf(IDAT) != -1) hasImageData = true
            } else {
                data.skip(size - headerSize)
            }
        } catch (_: EOFException) {
            if (type in HEIF_BOXES) return true
            break
        }
    }
    return !hasMeta || !hasImageData
}
