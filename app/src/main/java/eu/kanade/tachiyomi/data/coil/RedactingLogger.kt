package eu.kanade.tachiyomi.data.coil

import coil3.util.Logger

/**
 * Hides API keys, tokens and passwords in what the image loader logs. It logs whole cover URLs, and some servers,
 * such as Kavita, take the user's key in them.
 */
internal class RedactingLogger(private val logger: Logger) : Logger by logger {

    override fun log(tag: String, level: Logger.Level, message: String?, throwable: Throwable?) {
        // Errors can have the URL in their own message, so they're logged as text
        val text = listOfNotNull(message, throwable?.stackTraceToString()).joinToString("\n")
        logger.log(tag, level, redact(text), null)
    }

    companion object {
        private val secretParameter =
            Regex("""([?&][^=&\s]*(?:key|token|secret|password|auth|signature)[^=&\s]*=)[^&#\s,)\]"']+""", RegexOption.IGNORE_CASE)
        private val userInfo = Regex("""(://)[^/@\s]+@""")

        fun redact(text: String): String = text.replace(secretParameter, "$1<hidden>").replace(userInfo, "$1<hidden>@")
    }
}
