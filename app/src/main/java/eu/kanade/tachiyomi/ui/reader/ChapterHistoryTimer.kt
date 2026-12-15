package eu.kanade.tachiyomi.ui.reader

/** Consume a reading interval before scheduling its write, even when the database is busy. */
internal class ChapterHistoryTimer {
    private var startedAt: Long? = null

    @Synchronized
    fun start(now: Long) {
        if (startedAt == null) startedAt = now
    }

    @Synchronized
    fun stop(now: Long): Long? {
        val start = startedAt ?: return null
        startedAt = null
        return (now - start).coerceAtLeast(0)
    }
}
