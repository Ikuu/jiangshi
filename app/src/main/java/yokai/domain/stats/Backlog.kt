package yokai.domain.stats

import eu.kanade.tachiyomi.core.preference.Preference
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import java.time.LocalDate

/** Last observed unread count on each local day. Missing days are unknown, including before installation. */
object Backlog {
    const val KEY = "daily_library_backlog"

    fun decode(entries: Set<String>): Map<LocalDate, Int> = entries.mapNotNull { entry ->
        val count = entry.substringAfter(':', "").toIntOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
        val day = runCatching { LocalDate.parse(entry.substringBefore(':')) }.getOrNull() ?: return@mapNotNull null
        day to count
    }.toMap().toSortedMap()

    fun encode(history: Map<LocalDate, Int>): Set<String> =
        history.mapTo(mutableSetOf()) { (date, count) -> "$date:$count" }

    @Synchronized
    fun record(
        pref: Preference<Set<String>>,
        library: List<LibraryManga>,
        today: LocalDate = LocalDate.now(),
    ) {
        val entries = pref.get()
        val seen = mutableSetOf<Long?>()
        val count = library.sumOf { if (seen.add(it.manga.id)) it.unread else 0 }
        if ("$today:$count" in entries || (library.isEmpty() && entries.isEmpty())) return
        pref.set(entries.filterNot { it.startsWith("$today:") }.toSet() + "$today:$count")
    }
}
