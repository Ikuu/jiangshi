package yokai.core.migration

import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import yokai.core.migration.migrations.previousJiangshiVersion

class JiangshiMigrationsTest {
    private val ran = mutableListOf<String>()

    private fun migration(name: String, version: Float) = Migration.of(version) { ran.add(name) }

    private fun update(upstream: IntRange, own: IntRange) = runBlocking {
        ran.clear()
        val yokai = listOf(migration("yokai 150", 150f), migration("yokai 163", 163f))
        val jiangshi = listOf(migration("always", Migration.ALWAYS), migration("own 11500", 11500f), migration("own 11600", 11600f))
        Migrator.initialize(
            listOf(
                Migrator.Stage(upstream.first, upstream.last, yokai) {},
                Migrator.Stage(own.first, own.last, jiangshi) {},
            ),
        )
        Migrator.await()
        Migrator.release()
        ran.toList()
    }

    @Test
    fun `updating from a version without its own number runs Jiangshi's migrations but not Yokai's again`() {
        val previous = previousJiangshiVersion(saved = 0, savedUpstream = 162)
        assertEquals(listOf("always", "own 11500"), update(162..162, previous..11500))
    }

    @Test
    fun `a new install only runs what every update does`() {
        val previous = previousJiangshiVersion(saved = 0, savedUpstream = 0)
        assertEquals(listOf("always"), update(0..162, previous..11500))
    }

    @Test
    fun `later updates run only what's new, from Yokai first`() {
        assertEquals(listOf("yokai 163", "always", "own 11600"), update(162..163, previousJiangshiVersion(11500, 162)..11600))
        assertEquals(emptyList<String>(), update(163..163, previousJiangshiVersion(11600, 163)..11600))
    }

    @Test
    fun `the version code comes from the version`() {
        val (major, minor, patch) = BuildConfig.VERSION_NAME.substringBefore('-').split('.').map { it.toInt() }
        assertEquals(major * 10_000 + minor * 100 + patch, BuildConfig.VERSION_CODE)
        assertTrue(BuildConfig.VERSION_CODE > BuildConfig.UPSTREAM_VERSION_CODE)
    }
}
