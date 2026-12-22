package yokai.core.migration.migrations

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import yokai.core.migration.Migration

/** Yokai's migrations, which go by its versionCode. */
val migrations: ImmutableList<Migration> = persistentListOf(
    CutoutMigration(),
    ExtensionInstallerEnumMigration(),
    RepoJsonMigration(),
    ThePurgeMigration(),
)

/**
 * Jiangshi's own migrations, which go by its versionCode: one with version 11500 runs when updating to 1.15.0 or later
 * from anything before it. Always ones run after every update.
 */
val jiangshiMigrations: ImmutableList<Migration> = persistentListOf(
    SetupAppUpdateMigration(),
    SetupBackupCreateMigration(),
    SetupExtensionUpdateMigration(),
    SetupLibraryUpdateMigration(),
)

/** Stands for any version before 1.15.0, which didn't save Jiangshi's own version. */
private const val BEFORE_OWN_VERSION = 1

/**
 * The version Jiangshi's migrations start from. [saved] is the one from the last run, or 0 if there isn't one, which is
 * a new install unless Yokai's version was saved.
 */
internal fun previousJiangshiVersion(saved: Int, savedUpstream: Int): Int =
    if (saved == 0 && savedUpstream > 0) BEFORE_OWN_VERSION else saved
