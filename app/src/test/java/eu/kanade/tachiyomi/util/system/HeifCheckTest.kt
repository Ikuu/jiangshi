package eu.kanade.tachiyomi.util.system

import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HeifCheckTest {
    private fun box(type: String, content: ByteArray) =
        Buffer().writeInt(content.size + 8).writeUtf8(type).write(content).readByteArray()

    private val ftyp = box("ftyp", "avif\u0000\u0000\u0000\u0000avifmif1".encodeToByteArray())
    private val meta = box("meta", ByteArray(300))
    private val image = ftyp + meta + box("mdat", ByteArray(5000))

    private fun isBroken(bytes: ByteArray) = Buffer().write(bytes).isBrokenHeif()

    @Test
    fun `a whole image is fine`() = assertFalse(isBroken(image))

    @Test
    fun `an image cut short anywhere is broken`() {
        // Any shorter and the decoder doesn't take it for an AVIF
        for (length in 12 until image.size) {
            assertTrue(isBroken(image.copyOf(length)), "$length bytes")
        }
    }

    @Test
    fun `data after the image is ignored`() {
        assertFalse(isBroken(image + ByteArray(100)))
        assertFalse(isBroken(image + ByteArray(100) { 0x41 }))
    }

    @Test
    fun `boxes with a long size or none are followed`() {
        val long = Buffer().writeInt(1).writeUtf8("mdat").writeLong(5016).write(ByteArray(5000)).readByteArray()
        assertFalse(isBroken(ftyp + meta + long))
        assertTrue(isBroken(ftyp + meta + long.copyOf(4000)))
        val untilEnd = Buffer().writeInt(0).writeUtf8("mdat").write(ByteArray(5000)).readByteArray()
        assertFalse(isBroken(ftyp + meta + untilEnd))
    }

    @Test
    fun `an image kept with its details is fine`() {
        val meta = box("meta", ByteArray(100) + box("idat", ByteArray(50)))
        assertFalse(isBroken(ftyp + meta))
        assertTrue(isBroken(ftyp + meta.copyOf(120)))
    }

    @Test
    fun `other formats are left alone`() {
        assertFalse(isBroken(ByteArray(0)))
        assertFalse(isBroken(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + ByteArray(100)))
    }

    @Test
    fun `the source isn't consumed`() {
        val source = Buffer().write(image)
        source.isBrokenHeif()
        assertEquals(image.size.toLong(), source.size)
    }
}
