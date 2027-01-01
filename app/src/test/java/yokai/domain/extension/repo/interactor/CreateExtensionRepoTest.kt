package yokai.domain.extension.repo.interactor

import eu.kanade.tachiyomi.extension.api.ExtensionIndexDto
import eu.kanade.tachiyomi.network.NetworkHelper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import yokai.domain.extension.repo.ExtensionRepoRepository

class CreateExtensionRepoTest {
    private val files = mutableMapOf<String, ByteArray>()
    private val repository = mockk<ExtensionRepoRepository> {
        coEvery { insertRepository(any(), any(), any(), any(), any()) } returns Unit
    }
    private val index = ExtensionIndexDto(
        name = "Example",
        badgeLabel = "EX",
        signingKey = "abc123",
        contact = ExtensionIndexDto.Contact(website = "https://example.org"),
    )
    private val repoJson =
        """{"meta":{"name":"Older","website":"https://older.example.org","signingKeyFingerprint":"def456"}}"""

    @BeforeEach
    fun setUp() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val file = files[chain.request().url.toString()]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (file == null) 404 else 200).message("")
                .body((file ?: ByteArray(0)).toResponseBody()).build()
        }.build()
        startKoin {
            modules(
                module {
                    single { mockk<NetworkHelper> { every { this@mockk.client } returns client } }
                    single { Json { ignoreUnknownKeys = true } }
                },
            )
        }
    }

    @AfterEach
    fun tearDown() = stopKoin()

    private fun add(url: String) = runBlocking { CreateExtensionRepo(repository).await(url) }

    private fun gzip(bytes: ByteArray): ByteArray {
        val buffer = Buffer()
        GzipSink(buffer).buffer().use { it.write(bytes) }
        return buffer.readByteArray()
    }

    @Test
    fun `a repo with only a gzipped index can be added`() {
        files["$BASE/index.pb"] = gzip(ProtoBuf.encodeToByteArray(index))

        assertEquals(
            CreateExtensionRepo.Result.Success,
            add("https://github.com/example/extensions/raw/repo/index.pb"),
        )
        coVerify { repository.insertRepository(BASE, "Example", "EX", "https://example.org", "abc123") }
    }

    @Test
    fun `an older repo is still added from its repo json`() {
        files["$BASE/repo.json"] = repoJson.toByteArray()

        assertEquals(CreateExtensionRepo.Result.Success, add("$BASE/index.min.json"))
        coVerify { repository.insertRepository(BASE, "Older", null, "https://older.example.org", "def456") }
    }

    @Test
    fun `an index without a signing key falls back to repo json`() {
        files["$BASE/index.pb"] = ProtoBuf.encodeToByteArray(index.copy(signingKey = ""))
        files["$BASE/repo.json"] = repoJson.toByteArray()

        assertEquals(CreateExtensionRepo.Result.Success, add(BASE))
        coVerify { repository.insertRepository(BASE, "Older", null, "https://older.example.org", "def456") }
    }

    @Test
    fun `a URL with neither file is invalid`() {
        assertEquals(CreateExtensionRepo.Result.InvalidUrl, add(BASE))
        coVerify(exactly = 0) { repository.insertRepository(any(), any(), any(), any(), any()) }
    }

    private companion object {
        const val BASE = "https://raw.githubusercontent.com/example/extensions/repo"
    }
}
