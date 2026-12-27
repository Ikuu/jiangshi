package eu.kanade.tachiyomi.data.backup.restore

import android.content.Context
import android.net.Uri
import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.data.backup.BackupNotifier
import eu.kanade.tachiyomi.data.track.DelayedTrackingUpdateJob
import eu.kanade.tachiyomi.data.backup.models.BackupSync
import eu.kanade.tachiyomi.data.backup.models.BackupSeries
import eu.kanade.tachiyomi.data.backup.models.BackupReadingSession
import eu.kanade.tachiyomi.data.backup.models.BackupFavouritePage
import eu.kanade.tachiyomi.data.favourites.FavouritePages
import eu.kanade.tachiyomi.data.backup.restore.restorers.CategoriesBackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.MangaBackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.PreferenceBackupRestorer
import eu.kanade.tachiyomi.data.track.SyncRecords
import eu.kanade.tachiyomi.util.BackupUtil
import eu.kanade.tachiyomi.util.system.createFileInCacheDir
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import uy.kohesive.injekt.injectLazy
import yokai.domain.stats.interactor.InsertReadingSession
import yokai.i18n.MR
import yokai.util.lang.getString
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class BackupRestorer(
    val context: Context,
    val notifier: BackupNotifier,
    private val categoriesBackupRestorer: CategoriesBackupRestorer = CategoriesBackupRestorer(),
    private val mangaBackupRestorer: MangaBackupRestorer = MangaBackupRestorer(),
    private val preferenceBackupRestorer: PreferenceBackupRestorer = PreferenceBackupRestorer(context),
) {
    private val syncRecords: SyncRecords by injectLazy()
    private val insertReadingSession: InsertReadingSession by injectLazy()
    private val favouritePages: FavouritePages by injectLazy()
    private var restoreAmount = 0
    private var restoreProgress = 0

    /**
     * Mapping of source ID to source name from backup data
     */
    private var sourceMapping: Map<Long, String> = emptyMap()

    private val errors = mutableListOf<Pair<Date, String>>()

    suspend fun restore(uri: Uri) {
        val startTime = System.currentTimeMillis()
        restoreProgress = 0
        errors.clear()

        performRestore(uri)

        val endTime = System.currentTimeMillis()
        val time = endTime - startTime

        val logFile = writeErrorLog()

        notifier.showRestoreComplete(time, errors.size, logFile.parent, logFile.name)
    }

    private suspend fun performRestore(uri: Uri) {
        val backup = BackupUtil.decodeBackup(context, uri)

        restoreAmount = backup.backupManga.size + 4 // +4 for categories, app prefs, source prefs, reading stats

        sourceMapping = backup.backupSources.associate { it.sourceId to it.name }

        coroutineScope {
            // Restore categories
            if (backup.backupCategories.isNotEmpty()) {
                ensureActive()
                categoriesBackupRestorer.restoreCategories(backup.backupCategories) {
                    restoreProgress += 1
                    showRestoreProgress(restoreProgress, restoreAmount, context.getString(MR.strings.categories))
                }
            }

            ensureActive()
            preferenceBackupRestorer.restoreAppPreferences(backup.backupPreferences) {
                restoreProgress += 1
                showRestoreProgress(restoreProgress, restoreAmount, context.getString(MR.strings.app_settings))
            }
            ensureActive()
            preferenceBackupRestorer.restoreSourcePreferences(backup.backupSourcePreferences) {
                restoreProgress += 1
                showRestoreProgress(restoreProgress, restoreAmount, context.getString(MR.strings.source_settings))
            }

            ensureActive()
            restoreReadingSessions(backup.backupReadingSessions)
            restoreFavouritePages(backup.backupFavouritePages)

            val restored = mutableMapOf<BackupSeries, Long>()
            val inserted = mutableSetOf<Long>()
            backup.backupManga.forEach {
                ensureActive()
                mangaBackupRestorer.restoreManga(
                    it,
                    backup.backupCategories,
                    onRestored = { manga, isNew ->
                        manga.id?.let { id ->
                            restored[BackupSeries(manga.source, manga.url)] = id
                            if (isNew) inserted.add(id)
                        }
                    },
                    onComplete = { manga ->
                        restoreProgress += 1
                        showRestoreProgress(restoreProgress, restoreAmount, manga.title)
                    },
                    onError = { manga, e ->
                        val sourceName = sourceMapping[manga.source] ?: manga.source.toString()
                        errors.add(Date() to "${manga.title} [$sourceName]: ${e.message}")
                    },
                )
            }
            val links = syncRecords.export()[BackupSync.LINKS].orEmpty()
            val sync = BackupSync.remap(backup.backupSync, restored, inserted, links)
            syncRecords.import(sync)
            if (sync.keys.any { it != BackupSync.LINKS }) DelayedTrackingUpdateJob.setupTask(context)
        }
    }

    private suspend fun restoreFavouritePages(pages: List<BackupFavouritePage>) {
        try {
            if (pages.isNotEmpty()) favouritePages.addMissing(pages.map { it.toFavouritePage() })
        } catch (e: Exception) {
            Logger.e(e) { "Unable to restore favourite pages" }
            errors.add(Date() to "${context.getString(MR.strings.favourite_pages)}: ${e.message}")
        }
    }

    private suspend fun restoreReadingSessions(sessions: List<BackupReadingSession>) {
        try {
            if (sessions.isNotEmpty()) {
                insertReadingSession.awaitAll(sessions.map { it.toReadingSession() })
            }
        } catch (e: Exception) {
            Logger.e(e) { "Unable to restore reading stats" }
            errors.add(Date() to "${context.getString(MR.strings.statistics)}: ${e.message}")
        }
        restoreProgress += 1
        showRestoreProgress(restoreProgress, restoreAmount, context.getString(MR.strings.statistics))
    }

    /**
     * Called to update dialog in [BackupConst]
     *
     * @param progress restore progress
     * @param amount total restoreAmount of manga
     * @param title title of restored manga
     */
    private fun showRestoreProgress(
        progress: Int,
        amount: Int,
        title: String,
    ) {
        notifier.showRestoreProgress(title, progress, amount)
    }

    internal fun writeErrorLog(): File {
        try {
            if (errors.isNotEmpty()) {
                val file = context.createFileInCacheDir("jiangshi_restore.txt")
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

                file.bufferedWriter().use { out ->
                    errors.forEach { (date, message) ->
                        out.write("[${sdf.format(date)}] $message\n")
                    }
                }
                return file
            }
        } catch (e: Exception) {
            // Empty
        }
        return File("")
    }
}
