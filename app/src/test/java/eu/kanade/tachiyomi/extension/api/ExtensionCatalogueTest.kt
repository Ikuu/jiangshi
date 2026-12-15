package eu.kanade.tachiyomi.extension.api

import eu.kanade.tachiyomi.extension.model.Extension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExtensionCatalogueTest {
    private val installed = Extension.Installed(
        "A", "a", "1", 1, 1.0, "en", false, null, emptyList(), null,
        isShared = false, repoUrl = "one",
    )
    private val first = Extension.Available(
        "A", "a", "1", 1, 1.0, "en", false, "a.apk", "", emptyList(), repoUrl = "one",
    )
    private val second = first.copy(pkgName = "b", repoUrl = "two", versionCode = 2)
    private val repos = setOf("one", "two")

    @Test
    fun `outage keeps last known state while successful repositories update`() {
        val partial = ExtensionCatalogue(listOf(second), setOf("one"), repos)
        assertEquals(installed, partial.refresh(installed))
        assertFalse(partial.refresh(installed.copy(repoUrl = null)).isObsolete)
        assertTrue(partial.refresh(installed.copy(pkgName = "b", repoUrl = "two")).hasUpdate)
        assertEquals(listOf(second, first), partial.displayList(listOf(first)))
        assertEquals(listOf(second), partial.available)
        assertEquals(null, partial.availableUpdate(installed.copy(hasUpdate = true)))
        assertEquals(second, partial.availableUpdate(installed.copy(pkgName = "b")))
    }

    @Test
    fun `successful empty response clears update and recovery clears obsolete`() {
        val missing = ExtensionCatalogue(emptyList(), emptySet(), repos)
            .refresh(installed.copy(hasUpdate = true))
        assertTrue(missing.isObsolete)
        assertFalse(missing.hasUpdate)
        val restored = ExtensionCatalogue(listOf(first), emptySet(), repos).refresh(missing)
        assertFalse(restored.isObsolete)
        assertFalse(restored.hasUpdate)
    }

    @Test
    fun `successful repository disappearance is authoritative during an unrelated outage`() {
        val partial = ExtensionCatalogue(emptyList(), setOf("two"), repos)
        assertTrue(partial.refresh(installed).isObsolete)
        assertTrue(partial.displayList(listOf(first)).isEmpty())
    }
}
