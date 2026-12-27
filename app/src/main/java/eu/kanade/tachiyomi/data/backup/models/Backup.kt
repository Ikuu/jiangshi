package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.tachiyomi.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class Backup(
    @ProtoNumber(1) val backupManga: List<BackupManga>,
    @ProtoNumber(2) var backupCategories: List<BackupCategory> = emptyList(),
    //@ProtoNumber(100) var backupBrokenSources: List<BrokenBackupSource> = emptyList(),
    @ProtoNumber(101) var backupSources: List<BackupSource> = emptyList(),
    @ProtoNumber(104) var backupPreferences: List<BackupPreference> = emptyList(),
    @ProtoNumber(105) var backupSourcePreferences: List<BackupSourcePreferences> = emptyList(),
    // Jiangshi only, numbered well clear of fields other forks add
    @ProtoNumber(900) var backupReadingSessions: List<BackupReadingSession> = emptyList(),
    @ProtoNumber(901) val backupSync: List<BackupSync> = emptyList(),
    @ProtoNumber(902) val backupFavouritePages: List<BackupFavouritePage> = emptyList(),
) {

    companion object {
        val filenameRegex = """(${Regex.escape(BuildConfig.APPLICATION_ID)}|tachiyomi)?_\d+-\d+-\d+_\d+-\d+(?:-\d+-\d+)?\.(tachibk|proto\.gz)""".toRegex()

        fun getBackupFilename(): String {
            val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT).format(Date())
            return "${BuildConfig.APPLICATION_ID}_$date.tachibk"
        }
    }
}
