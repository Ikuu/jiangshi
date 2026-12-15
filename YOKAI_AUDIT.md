# Inherited Yōkai code audit

Reviewed Jiangshi `240d42ce9` against the common ancestor `843a59b20` and fetched Yōkai master `46640b096`. The findings below concern behaviour already present at the fork point. This is a targeted review of backups, history, downloads, migration and Android UI entry points. It does not establish which earlier project introduced each issue.

## Implementation status

The ten findings below describe the original revision. The local follow-up addresses all ten. Links in this section point to the original code. The [second review](#second-review) covers the five follow-up fixes.

- Automatic backups use a temporary file, verify both the written and published files, then prune previous copies. The filename includes seconds and milliseconds. A provider that refuses renaming will fail the backup and keep earlier copies.
- Restore matches all local chapters by series and path. It skips ambiguous existing duplicates and merges repeated incoming copies. It preserves completion, bookmarks and the furthest page among records with equal completion status. Existing duplicate rows and previously inflated durations are left intact because their original values cannot be inferred reliably.
- Reader increments and imported history snapshots use separate SQL. Clearing history deletes the selected records. Grouped queries rank visible chapters first. History export reads all chapter URLs and times for each series in one query.
- Download completion checks the page listing and rename results. A failed CBZ publication leaves the original page directory in place.
- Legacy edits are imported before observation, with existing database entries taking precedence. The importer retains files on conflicts or errors. The restored editor waits for its parent series. Category changes use one transaction and batches of up to 500 series.
- Run `python3 -m unittest discover -s tools` and `./gradlew testReleaseUnitTest testStandardReleaseUnitTest`. The storage tests simulate failed rename and validation callbacks. Real storage providers and Android process recreation remain untested.

## High priority

### 1. Automatic backups can delete the last good copy before a failed write

[BackupCreator.kt, lines 60–110](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/backup/create/BackupCreator.kt#L60) removes older files before creating, writing or validating the replacement. [Settings](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/yokai/presentation/settings/screen/SettingsDataScreen.kt#L240) permit retaining one backup. At that setting, a successful deletion followed by a failed write can leave zero copies. The default is five.

Write to a distinct temporary name, validate, publish, then prune. Verify that a failed create, write, validation or rename preserves the previous backup at retention one. Include two attempts in the same minute because the current filename has minute precision. Identified by control flow.

### 2. History can be assigned to a different series

[MangaBackupRestorer.kt, lines 168 and 211–234](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/backup/restore/restorers/MangaBackupRestorer.kt#L211) drops the series identity. Both history and fallback chapter lookups use only a URL. Two sources can share a relative path such as `/1`. In SQLite, restoring B found A's history when only A had history. With both present, [the query](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/data/src/commonMain/sqldelight/tachiyomi/data/history.sq#L38) returned two rows to a caller expecting at most one. An exception there also skips later tracker and exclusion restoration for that series.

Pass the restored manga ID, resolve the chapter within the series, then update history by chapter ID. Skip and report ambiguous matches. Test both existing and missing history with identical paths under two sources.

### 3. Repeated restores duplicate chapters from excluded groups

[Backup creation](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/backup/create/creators/MangaBackupCreator.kt#L51) includes every chapter. [Restore](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/backup/restore/restorers/MangaBackupRestorer.kt#L131) searches only visible chapters. An excluded chapter looks new and the database permits another copy. One hidden row became three after two simulated imports.

Load every existing chapter once and index by URL within the series. Handle existing duplicates explicitly. This also removes a linear search for each incoming chapter. Avoid deleting existing duplicates without reconciling bookmarks, progress and history.

### 4. Download finalisation can report success after a failed rename

[Downloader.kt, lines 404–414](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/download/Downloader.kt#L404) and [lines 607–615](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/download/Downloader.kt#L607) ignore the result of both final renames. The CBZ path deletes the source pages even when the archive keeps its temporary name. A failed directory listing can also skip writing all entries. The cache and UI can then report a completed download.

Require a successful listing, a complete archive and a successful final rename before cleanup or cache publication. Simulate a storage provider returning false on rename or null on listing. Confirm temporary data remains available for retry. Identified by control flow.

## Other correctness and performance findings

### 5. Legacy reading duration doubles on repeated restore

[Restore](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/backup/restore/restorers/MangaBackupRestorer.kt#L219) takes the maximum of local and backup durations. [History upsert](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/data/src/commonMain/sqldelight/tachiyomi/data/history.sq#L12) adds that value to the existing duration. Starting with 60,000 ms, two imports of the same 60,000 ms snapshot produced 120,000 then 240,000 ms. This is separate from Jiangshi's reading_sessions table.

Use a snapshot merge for restore and source migration. Preserve additive writes for reader activity. [Removing history](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/ui/recents/RecentsPresenter.kt#L649) also sends zero through the additive path, which hides the row but retains its duration. Test repeated imports, reversed order, ordinary reading and explicit clearing separately.

### 6. Older backups can rewind unfinished chapters

[Chapter restore](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/backup/restore/restorers/MangaBackupRestorer.kt#L139) keeps a local nonzero page only when the incoming page is zero or a local completion takes precedence. With both copies unfinished, local page 40 and backup page 5 produce page 5. When retaining the local page, the code can still write the incoming pages-left value. Choose a consistent progress policy and copy both fields from the same snapshot. Test older backups, re-reads and completed chapters. Identified by control flow.

### 7. Grouped history can hide an entire series

[History SQL](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/data/src/commonMain/sqldelight/tachiyomi/data/history.sq#L66) chooses the latest chapter before excluding hidden groups. In SQLite, a visible chapter followed by a hidden chapter left the series in ungrouped history but removed it from grouped history. Filter before selecting the latest row and break timestamp ties consistently. Check the related combined Recents query too.

### 8. Legacy custom edits may never migrate

[CustomMangaManager.kt](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/library/CustomMangaManager.kt#L45) places file import after collection of a long-lived SQLDelight flow. Under normal observation the import is never reached. Moving it earlier alone is unsafe. The save callback at line 158 ignores [Result.Error](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/yokai/domain/library/custom/interactor/CreateCustomManga.kt#L19) and can delete the source file after a failed database write. Import before observing, preserve newer database edits and delete the legacy file only after confirmed success. This concerns legacy edits.json and ComicInfoEdits.xml files. Identified by control flow.

### 9. Restoring the edit dialog can crash after a series is removed

[EditMangaDialog.kt, line 77](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/ui/manga/EditMangaDialog.kt#L77) blocks on a database lookup and force-unwraps the result. Recreating the dialog with a missing record can throw even though the main series screen now handles this case. Load asynchronously and dismiss if the record no longer exists. Test process recreation with an open edit dialog. Identified by control flow.

### 10. Bulk category edits block the UI once per series

[SetCategoriesSheet.kt, lines 264–303](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/ui/category/addtolibrary/SetCategoriesSheet.kt#L264) calls runBlocking for each selected series and again for the final write in a click handler. A 500-series selection performs 500 blocking membership reads before saving. Batch the reads and use one asynchronous transaction. Preserve mixed selections and report failure before dismissing. This is a call count, not a measured device latency.

## Verification and limits

For findings 2, 3, 5 and 7, an in-memory SQLite harness ran the repository's named chapter and history statements at all three revisions. It used a minimal manga table, removed SQLDelight Boolean annotations and modelled the Kotlin restore decisions. All three revisions produced the same results. These tests exercise query behaviour rather than a complete Android backup import. The remaining findings are from source review. No user library, server or device was modified.

## Second review

All five findings below were traced in `240d42ce9` and were also present at the fork point. The original source links are pinned to that revision. The follow-up changes address them as follows.

| Area | Change | Regression coverage |
| --- | --- | --- |
| Reader | [ChapterHistoryTimer](app/src/main/java/eu/kanade/tachiyomi/ui/reader/ChapterHistoryTimer.kt) captures elapsed time before asynchronous writes. SQLite keeps the latest last-read timestamp. | Delayed writes, repeated pauses and out-of-order saves |
| Dynamic categories | [LibraryUpdateJob](app/src/main/java/eu/kanade/tachiyomi/data/library/LibraryUpdateJob.kt) persists unique IDs in sequential WorkManager requests of up to 500 each. Cancelling manual updates cancels the chain. | 1,251 IDs round-tripped through serialized WorkManager inputs, repeated and empty selections |
| Exclusions | [LibraryUpdateSelection](app/src/main/java/eu/kanade/tachiyomi/data/library/LibraryUpdateSelection.kt) excludes series IDs before deduplication. Explicit single-category requests keep their existing behaviour. | Both row orders with and without an inclusion list |
| Worker lifecycle | A single worker owns the update slot through setup and cleanup. The slot is released in a finally block. | Failed setup, cancellation, contention and subsequent acquisition |
| Extensions | [ExtensionCatalogue](app/src/main/java/eu/kanade/tachiyomi/extension/api/ExtensionCatalogue.kt) tracks repository failures separately. The UI can retain cached entries, while scheduled installations use only fresh results. | Partial outage, successful empty response, recovery and stale update badges |

These tests exercise the decision logic and serialized inputs. Android process recreation, stopping an active WorkManager chain and live extension repositories still need device verification. Large dynamic categories may report progress separately for each batch. Already queued requests from older builds cannot recover IDs that were only held in memory.

### Reader

**High priority — chapter changes can lose legacy reading time.** [ReaderViewModel](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderViewModel.kt#L354) calls flushReadTimer followed immediately by restartReadTimer. The [asynchronous save](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderViewModel.kt#L848) reads the shared start time later, then clears it after a database write. It can calculate the previous duration from the new start time or erase the next chapter's timer. The separate reading-session timer is unaffected. Capture and reset the old timer synchronously and pass immutable values to the writer. Test with the first save suspended across the next chapter start and a rapid pause and resume.

### Library updates

**High priority — dynamic category selection is lost on process restart.** [LibraryUpdateJob.startNow](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/library/LibraryUpdateJob.kt#L768) puts one ID in WorkManager input and keeps the rest in a process-wide list. [The worker](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/library/LibraryUpdateJob.kt#L172) needs that list to reconstruct the request. Queuing A, B and C and restarting before execution leaves only A. An empty selection also reaches subList(1, 0), which throws. Persist the selection by job ID, handle empty requests explicitly and test recreation and concurrent requests.

**Medium priority — exclusions depend on category order.** [Selection](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/library/LibraryUpdateJob.kt#L546) keeps the first row for each series, then subtracts whole [LibraryManga records](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/database/models/LibraryManga.kt#L6), whose equality includes category. A series in both an ordinary and an excluded category can be included or omitted depending on which row came first. Define the precedence of explicit exclusions and filter by series ID before deduplication. Test both input orders.

**Medium priority — setup failures can block later automatic updates.** [The worker](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/data/library/LibraryUpdateJob.kt#L147) assigns its shared instance before reading the library. The finally block that clears it starts after those reads. An exception during setup can leave the weak-reference wrapper non-null, making scheduled jobs retry even after its referent is gone. Include setup in the cleanup scope and test a failed query followed by another scheduled run.

### Extension management

**Medium priority — a repository outage can leave incorrect extension status.** [ExtensionApi](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/extension/api/ExtensionApi.kt#L45) converts a failed repository request into an empty list. When another repository succeeds, [ExtensionManager](https://github.com/Ikuu/jiangshi/blob/240d42ce9d9d3c68c65cdd99494dc1769f01e92a/app/src/main/java/eu/kanade/tachiyomi/extension/ExtensionManager.kt#L219) can mark the missing repository's extensions obsolete. When a package returns, the copy operation preserves the old obsolete flag. Missing packages can also retain a stale update badge. Track successful fetches by repository and recalculate both flags on recovery. Test two repositories, one temporary failure and a successful refresh with the same package version.
