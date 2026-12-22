package eu.kanade.tachiyomi.data.track.kavita

import eu.kanade.tachiyomi.BuildConfig
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import okhttp3.Interceptor
import okhttp3.Response

internal class KavitaInterceptor(private val tokens: KavitaTokens) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val apiUrl = KavitaApi.getApiFromUrl(chain.request().url.toString())
        val token = tokens.get(apiUrl)
        val response = chain.proceedWith(token)
        if (response.code != HTTP_UNAUTHORIZED) return response

        // The token ran out or the server was reset. Only tried once, in case the account can't do this at all.
        response.close()
        return chain.proceedWith(tokens.get(apiUrl, rejected = token))
    }

    private fun Interceptor.Chain.proceedWith(token: String): Response = proceed(
        request().newBuilder()
            .header("Authorization", "Bearer $token")
            .header("User-Agent", "Ikuu/jiangshi/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
            .build(),
    )
}
