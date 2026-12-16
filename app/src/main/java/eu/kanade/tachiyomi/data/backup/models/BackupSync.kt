package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class BackupSeries(@ProtoNumber(1) val source: Long, @ProtoNumber(2) val url: String)

/** Only the part after the local manga ID is portable. Links need two portable identities. */
@Serializable
data class BackupSync(
    @ProtoNumber(1) val series: BackupSeries,
    @ProtoNumber(2) val key: String,
    @ProtoNumber(3) val other: BackupSeries? = null,
    @ProtoNumber(4) val value: String = "",
) {
    companion object {
        const val LINKS = "linked_series"
        const val READS = "suwayomi_pending_marks"
        const val BOOKMARKS = "suwayomi_pending_bookmarks"
        const val KAVITA = "kavita_pending_marks"
        private const val TRACKS = PreferenceKeys.trackingsToAddOnline
        private val portable = setOf(LINKS, READS, BOOKMARKS, KAVITA, TRACKS)

        // Initial-sync flags belong to this installation. A new device must reconcile its own library.
        val localKeys = portable + setOf("suwayomi_synced_series", "suwayomi_bookmark_synced_series")

        fun capture(settings: Map<String, *>, series: Map<Long, BackupSeries>): List<BackupSync> =
            portable.flatMap { key ->
                (settings[key] as? Set<*>).orEmpty().filterIsInstance<String>().mapNotNull { entry ->
                    val id = entry.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
                    val here = series[id] ?: return@mapNotNull null
                    val tail = entry.substringAfter(':', "")
                    if (key == LINKS) {
                        val other = series[tail.toLongOrNull()] ?: return@mapNotNull null
                        BackupSync(here, key, other)
                    } else {
                        BackupSync(here, key, value = tail)
                    }
                }
            }

        /** Only successful restores participate. Never replay an old queue over an existing library entry. */
        fun remap(
            records: List<BackupSync>,
            restored: Map<BackupSeries, Long>,
            inserted: Set<Long>,
            existingLinks: Set<String>,
        ): Map<String, Set<String>> {
            val used = existingLinks.flatMapTo(mutableSetOf()) { it.split(':').mapNotNull(String::toLongOrNull) }
            val result = mutableMapOf<String, MutableSet<String>>()
            for (record in records) {
                val id = restored[record.series] ?: continue
                val key = record.key
                val tail = if (key == LINKS) {
                    val other = restored[record.other] ?: continue
                    if (id == other || id in used || other in used) continue
                    used.add(id)
                    used.add(other)
                    other.toString()
                } else {
                    if (id !in inserted || !record.validUpdate()) continue
                    record.value
                }
                result.getOrPut(key) { mutableSetOf() }.add("$id:$tail")
            }
            return result
        }
    }

    private fun validUpdate(): Boolean {
        val (item, state) = value.split(':').takeIf { it.size == 2 } ?: return false
        fun String.chapter() = toFloatOrNull()?.let { it.isFinite() && it >= 0f } == true
        val mark = state == "0" || state == "1"
        return when (key) {
            READS, BOOKMARKS -> item.chapter() && mark
            KAVITA -> item.toIntOrNull() != null && mark
            TRACKS -> item.toLongOrNull() != null && state.chapter()
            else -> false
        }
    }
}
