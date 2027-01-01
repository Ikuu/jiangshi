package yokai.domain.extension.repo.service

import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.extension.api.decodeExtensionIndex
import eu.kanade.tachiyomi.extension.api.toExtensionRepo
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import eu.kanade.tachiyomi.util.system.withIOContext
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.OkHttpClient
import yokai.domain.extension.repo.model.ExtensionRepo

class ExtensionRepoService(
    private val client: OkHttpClient,
) {

    /**
     * Current repos describe themselves in `index.pb` and may not have a `repo.json`,
     * which older repos still rely on.
     */
    suspend fun fetchRepoDetails(
        repo: String,
    ): ExtensionRepo? {
        return withIOContext {
            fetchFromIndex(repo) ?: fetchFromRepoJson(repo)
        }
    }

    private suspend fun fetchFromIndex(repo: String): ExtensionRepo? {
        return try {
            val response = client.newCall(GET("$repo/index.pb")).awaitSuccess()
            ProtoBuf.decodeExtensionIndex(response.body.source()).toExtensionRepo(baseUrl = repo)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.d(e) { "No repo details in the index at $repo, falling back to repo.json" }
            null
        }
    }

    private suspend fun fetchFromRepoJson(repo: String): ExtensionRepo? {
        return try {
            client.newCall(GET("$repo/repo.json"))
                .awaitSuccess()
                .parseAs<ExtensionRepoMetaDto>()
                .toExtensionRepo(baseUrl = repo)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.e(e) { "Failed to fetch repo details" }
            null
        }
    }
}
