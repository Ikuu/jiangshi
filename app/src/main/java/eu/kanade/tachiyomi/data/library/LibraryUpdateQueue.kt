package eu.kanade.tachiyomi.data.library

/**
 * Series waiting to be updated, by source. Each source has one worker taking from it, while more series can be added
 * from other threads.
 */
internal class LibraryUpdateQueue<T : Any>(private val sourceOf: (T) -> Long) {
    private val added = mutableListOf<T>()
    private val waiting = mutableMapOf<Long, ArrayDeque<T>>()

    /** Every series added so far, including ones already updated. */
    val all: List<T> @Synchronized get() = added.toList()

    val size: Int @Synchronized get() = added.size

    /** Adds the [items] that haven't been already, and returns the sources that need a worker started for them. */
    @Synchronized
    fun add(items: List<T>): List<Long> {
        val new = items.filter { it !in added }
        added.addAll(new)
        return new.groupBy(sourceOf).mapNotNull { (source, series) ->
            val existing = waiting[source]
            if (existing != null) {
                existing.addAll(series)
                null
            } else {
                waiting[source] = ArrayDeque(series)
                source
            }
        }
    }

    /** The next series for the source's worker, or null when it's done and a later [add] needs a new one. */
    @Synchronized
    fun next(source: Long): T? = waiting[source]?.removeFirstOrNull() ?: null.also { waiting.remove(source) }

    /** Drops what's waiting for a source whose worker can't go on. */
    @Synchronized
    fun abandon(source: Long) {
        waiting.remove(source)
    }
}
