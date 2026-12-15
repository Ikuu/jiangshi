package eu.kanade.tachiyomi.data.library

import eu.kanade.tachiyomi.data.database.models.LibraryManga
import java.util.concurrent.atomic.AtomicReference

/** Exclusion applies to a series even when another category supplies its first row. */
internal fun selectLibraryUpdates(
    rows: List<LibraryManga>,
    included: Set<Int>,
    excluded: Set<Int>,
): List<LibraryManga> {
    val blocked = rows.asSequence().filter { it.category in excluded }.map { it.manga.id }.toSet()
    return rows.filter { (included.isEmpty() || it.category in included) && it.manga.id !in blocked }
        .distinctBy { it.manga.id }
}

// Keep each serialized input comfortably below WorkManager's 10 KiB Data limit.
internal fun selectionBatches(rows: List<LibraryManga>): List<LongArray> =
    rows.mapNotNull { it.manga.id }.distinct().chunked(500).map { it.toLongArray() }

internal class ActiveUpdate<T : Any> {
    private val owner = AtomicReference<T?>(null)
    val current: T? get() = owner.get()

    suspend fun <R : Any> runIfIdle(worker: T, block: suspend () -> R): R? {
        if (!owner.compareAndSet(null, worker)) return null
        try {
            return block()
        } finally {
            owner.compareAndSet(worker, null)
        }
    }
}
