package eu.kanade.tachiyomi.util.manga

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class MangaCoverMetadataTest {
    @Test
    fun `a cover that isn't for a series in the app is left alone`() {
        assertDoesNotThrow { MangaCoverMetadata.setRatioAndColors(null, "https://server/cover", isInLibrary = false) }
    }
}
