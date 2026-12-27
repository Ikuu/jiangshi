package eu.kanade.tachiyomi.data.backup.create

import android.content.Context
import android.net.Uri
import co.touchlab.kermit.Logger
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.backup.BackupFileValidator
import eu.kanade.tachiyomi.data.backup.create.creators.CategoriesBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.MangaBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.PreferenceBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.SourcesBackupCreator
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupPreference
import eu.kanade.tachiyomi.data.backup.models.BackupSync
import eu.kanade.tachiyomi.data.backup.models.BackupSeries
import eu.kanade.tachiyomi.data.backup.models.BackupReadingSession
import eu.kanade.tachiyomi.data.backup.models.BackupFavouritePage
import eu.kanade.tachiyomi.data.favourites.FavouritePages
import eu.kanade.tachiyomi.data.track.SyncRecords
import eu.kanade.tachiyomi.data.backup.models.BackupSource
import eu.kanade.tachiyomi.data.backup.models.BackupSourcePreferences
import eu.kanade.tachiyomi.domain.manga.models.Manga
import java.io.FileOutputStream
import java.time.Instant
import kotlinx.serialization.protobuf.ProtoBuf
import okio.buffer
import okio.gzip
import okio.sink
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.backup.BackupPreferences
import yokai.domain.manga.interactor.GetManga
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.i18n.MR
import yokai.util.lang.getString

class BackupCreator(
    val context: Context,
    private val categoriesBackupCreator: CategoriesBackupCreator = CategoriesBackupCreator(),
    private val mangaBackupCreator: MangaBackupCreator = MangaBackupCreator(),
    private val preferenceBackupCreator: PreferenceBackupCreator = PreferenceBackupCreator(),
    private val sourcesBackupCreator: SourcesBackupCreator = SourcesBackupCreator(),
    private val syncRecords: SyncRecords = Injekt.get(),
    private val getManga: GetManga = Injekt.get(),
    private val getReadingSessions: GetReadingSessions = Injekt.get(),
    private val favouritePages: FavouritePages = Injekt.get(),
) {

    val parser = ProtoBuf
    private val backupPreferences: BackupPreferences = Injekt.get()

    /**
     * Create backup Json file from database
     *
     * @param uri path of Uri
     * @param isAutoBackup backup called from scheduled backup job
     */
    suspend fun createBackup(uri: Uri, options: BackupOptions, isAutoBackup: Boolean): String {
        val directory = if (isAutoBackup) {
            checkNotNull(UniFile.fromUri(context, uri)) { "Unable to retrieve backup directory" }
        } else null
        val filename = Backup.getBackupFilename()
        val file = if (directory != null) {
            check(directory.findFile(filename) == null) { "Backup already exists" }
            directory.createFile("$filename.${java.util.UUID.randomUUID()}.tmp")
        } else {
            UniFile.fromUri(context, uri)
        } ?: error("Unable to retrieve backup destination")

        var published = false
        try {
            if (!file.isFile) {
                throw IllegalStateException("Invalid backup destination")
            }

            val readNotFavorites = if (options.readManga) getManga.awaitReadNotFavorites() else emptyList()
            val mangas = (getManga.awaitFavorites() + readNotFavorites).associateBy { it.id }.toMutableMap()
            val sync = if (options.libraryEntries && options.tracking) {
                val records = syncRecords.export()
                // The far end of a link can be outside the library and still have no reading history.
                if (options.readManga) {
                    records[BackupSync.LINKS].orEmpty()
                        .flatMap { it.split(':') }.mapNotNull { it.toLongOrNull() }.distinct()
                        .filterNot { it in mangas }.forEach { id ->
                            getManga.awaitById(id)?.let { mangas[id] = it }
                        }
                }
                BackupSync.capture(records, mangas.values.associate { requireNotNull(it.id) to BackupSeries(it.source, it.url) })
            } else {
                emptyList()
            }
            val backupManga = backupMangas(mangas.values.toList(), options)
            val backup = Backup(
                backupManga = backupManga,
                backupSync = sync,
                backupCategories = backupCategories(options),
                backupSources = backupSources(backupManga),
                backupPreferences = backupAppPreferences(options),
                backupSourcePreferences = backupSourcePreferences(options),
                backupReadingSessions = backupReadingSessions(options),
                backupFavouritePages = if (options.libraryEntries) favouritePages.getAll().map(BackupFavouritePage::from) else emptyList(),
            )

            val byteArray = parser.encodeToByteArray(Backup.serializer(), backup)
            if (byteArray.isEmpty()) {
                throw IllegalStateException(context.getString(MR.strings.empty_backup_error))
            }

            file.openOutputStream().also {
                // Force overwrite old file
                (it as? FileOutputStream)?.channel?.truncate(0)
            }.sink().gzip().buffer().use { it.write(byteArray) }
            val validator = BackupFileValidator()
            validator.validate(context, file.uri)
            if (directory == null) return file.uri.toString()

            val completed = publishBackup(
                rename = { file.renameTo(filename) },
                validate = {
                    val result = checkNotNull(directory.findFile(filename)) { "Published backup missing" }
                    validator.validate(context, result.uri)
                    result.uri
                },
                prune = {
                    published = true
                    backupPreferences.lastAutoBackupTimestamp().set(Instant.now().toEpochMilli())
                    val previous = directory.listFiles { _, name ->
                        name != filename && Backup.filenameRegex.matches(name)
                    }.orEmpty().filter { it.isFile }
                    previous.sortedByDescending { it.name }
                        .drop((backupPreferences.numberOfBackups().get() - 1).coerceAtLeast(0))
                        .forEach { it.delete() }
                },
            )
            return completed.toString()
        } catch (e: Exception) {
            Logger.e(e) { "Backup failed: ${e.message}" }
            if (!published && directory != null) file.delete()
            throw e
        }
    }

    private suspend fun backupCategories(options: BackupOptions): List<BackupCategory> {
        if (!options.categories) return emptyList()

        return categoriesBackupCreator()
    }

    private suspend fun backupMangas(mangas: List<Manga>, options: BackupOptions): List<BackupManga> {
        if (!options.libraryEntries) return emptyList()

        return mangaBackupCreator(mangas, options)
    }

    private suspend fun backupReadingSessions(options: BackupOptions): List<BackupReadingSession> {
        if (!options.history) return emptyList()

        return getReadingSessions.awaitAll().map(BackupReadingSession::from)
    }

    private fun backupSources(mangas: List<BackupManga>): List<BackupSource> {
        return sourcesBackupCreator(mangas)
    }

    private fun backupAppPreferences(options: BackupOptions): List<BackupPreference> {
        if (!options.appPrefs) return emptyList()

        return preferenceBackupCreator.createApp(includePrivatePreferences = options.includePrivate)
    }

    private fun backupSourcePreferences(options: BackupOptions): List<BackupSourcePreferences> {
        if (!options.sourcePrefs) return emptyList()

        return preferenceBackupCreator.createSource(includePrivatePreferences = options.includePrivate)
    }
}

internal inline fun <T> publishBackup(rename: () -> Boolean, validate: () -> T, prune: () -> Unit): T {
    check(rename()) { "Unable to publish backup" }
    val result = validate()
    prune()
    return result
}
