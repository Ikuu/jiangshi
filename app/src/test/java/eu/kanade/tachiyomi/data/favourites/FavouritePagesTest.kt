package eu.kanade.tachiyomi.data.favourites

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.favourites.FavouritePage.State
import eu.kanade.tachiyomi.data.track.kavita.KavitaBookmarks
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import yokai.data.AndroidDatabaseHandler
import yokai.data.Database

class FavouritePagesTest {
    private val directory: File = Files.createTempDirectory("favourites").toFile()
    private val driver = JdbcSqliteDriver("jdbc:sqlite:${File(directory, "test.db").path}").also { Database.Schema.create(it) }
    private val images = File(directory, "images")
    private val favourites = FavouritePages(images, AndroidDatabaseHandler(Database(driver), driver))

    @AfterEach
    fun tearDown() {
        driver.close()
        directory.deleteRecursively()
    }

    private fun page(chapter: Int, page: Int, state: State = State.LOCAL) =
        FavouritePage(1, "https://server/api/Series/5", "Series", "/Chapter/$chapter", "Chapter", page, 100L, state)

    private val image = { "image".byteInputStream() }

    @Test
    fun `a page is kept with its image until it's removed`() = runTest {
        favourites.add(page(1, 3), image)
        val saved = favourites.getAll().single()
        assertEquals(page(1, 3), saved)
        assertEquals("image", favourites.image(saved).readText())

        favourites.remove(saved, onServer = false)
        assertTrue(favourites.getAll().isEmpty())
        assertFalse(favourites.image(saved).exists())
    }

    @Test
    fun `a page on a server is hidden until it's removed there`() = runTest {
        favourites.add(page(1, 3, State.ON_SERVER), image)
        favourites.remove(favourites.getAll().single(), onServer = true)
        assertTrue(favourites.getAll().isEmpty())
        assertEquals(State.REMOVING, favourites.getForSync(1).single().state)
        assertEquals(listOf(1L), favourites.waitingSources())
    }

    @Test
    fun `a change made while syncing isn't lost`() = runTest {
        val sending = page(1, 3)
        favourites.add(sending, image)
        favourites.remove(sending, onServer = true)
        // The sync finishes sending the page it read before it was removed
        favourites.setState(sending, State.ON_SERVER)
        assertEquals(State.REMOVING, favourites.getForSync(1).single().state)

        // Added again while its removal is being sent
        val removing = favourites.getForSync(1).single()
        favourites.add(sending, image)
        favourites.delete(removing)
        assertEquals(State.LOCAL, favourites.getAll().single().state)
        assertTrue(favourites.image(sending).exists())
    }

    @Test
    fun `pages already here are left alone by a restore`() = runTest {
        favourites.add(page(1, 3, State.ON_SERVER), image)
        favourites.addMissing(listOf(page(1, 3), page(1, 4)))
        assertEquals(mapOf(3 to State.ON_SERVER, 4 to State.LOCAL), favourites.getAll().associate { it.page to it.state })
    }

    @Test
    fun `an image that can't be saved leaves nothing behind`() {
        assertThrows(IOException::class.java) { favourites.saveImage(page(1, 3)) { throw IOException() } }
        assertTrue(images.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `syncing works out what to send, remove and bring in`() {
        val local = listOf(
            page(1, 1), page(1, 2), page(2, 1, State.ON_SERVER), page(2, 2, State.ON_SERVER),
            page(3, 1, State.REMOVING), page(3, 2, State.REMOVING),
        )
        val remote = listOf(page(1, 2), page(2, 1), page(3, 1), page(4, 1), page(4, 1)).map { it.copy(state = State.ON_SERVER) }
        val plan = KavitaBookmarks.plan(local, remote)
        assertEquals(listOf(local[0]), plan.send)
        assertEquals(listOf(local[1]), plan.confirm)
        assertEquals(listOf(local[4]), plan.remove)
        assertEquals(setOf(local[3], local[5]), plan.delete.toSet())
        assertEquals(listOf(remote[3]), plan.add)
    }

    @Test
    fun `chapters match by address, or by ID for Kavita`() {
        fun chapter(address: String) = Chapter.create().apply { url = address }
        assertTrue(isSameChapter(page(7, 1), chapter("/Chapter/7")))
        assertTrue(isSameChapter(page(7, 1), chapter("/Chapter/7_extra")))
        assertFalse(isSameChapter(page(7, 1), chapter("/Chapter/77")))
        assertTrue(isSameChapter(page(7, 1).copy(chapterUrl = "/read/a"), chapter("/read/a")))
        assertFalse(isSameChapter(page(7, 1).copy(chapterUrl = "/read/a"), chapter("/read/b")))
    }

    @Test
    fun `updating the app adds the table and keeps what's there`() = runTest {
        driver.execute(null, "DROP TABLE favourite_pages", 0)
        driver.execute(null, "INSERT INTO categories(_id, name, sort, flags, manga_order) VALUES (50, 'Kept', 0, 0, '')", 0)
        Database.Schema.migrate(driver, 33, Database.Schema.version)
        favourites.add(page(1, 3), image)
        assertEquals(1, favourites.getAll().size)
        assertTrue(Database(driver).categoriesQueries.findAll().executeAsList().any { it.name == "Kept" })
    }
}
