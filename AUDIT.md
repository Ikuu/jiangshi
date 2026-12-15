# Jiangshi 1.12.3 audit and follow-up

The baseline was Jiangshi `c28d2d748` and Yōkai master `46640b096`. The review focused on series navigation, server sync, reading history and the inherited paths they call. It did not cover every screen or extension.

## Fork maintenance

The merge base is `843a59b20`. Jiangshi had 96 unique commits, 483 changed files and 215 Kotlin files touched. Yōkai had four unique commits touching the series presenter and Android Gradle plugin catalogue. Jiangshi had added 459 lines and removed seven in that presenter.

Upstream commits `2f78e972f`, `9263bbad4` and `46640b096` addressed initialisation and synchronisation. The local fix keeps Jiangshi's resume refresh, server integrations and reading summary. No upstream commits were merged. [Contributing](CONTRIBUTING.md#reviewing-yōkai-changes) covers future comparisons and migration numbering.

## Findings and changes

### Opening a series by ID

The ID and Bundle constructors could reach chapter sorting before the series and sorter had been set. Startup also blocked the caller while loading data. [MangaDetailsSnapshot](app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaDetailsSnapshot.kt) now loads the series, exclusions and tracks off the UI thread. [The presenter](app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaDetailsPresenter.kt) creates the sorter before the controller starts subscriptions. A missing series closes the screen with a message. Observers follow the lifetime of the view.

Unit tests cover a populated series, ID lookup order and a missing record. They do not render the UI. On a device, check process recreation, shortcut launches, returning from the reader and a deleted series. Include an empty chapter list and excluded scanlators.

### Suwayomi downloads and sync

The single-item removal action used a chapter number to select every matching server ID. Two editions numbered 12 could both be deleted or dequeued. [Server chapter selection](app/src/main/java/eu/kanade/tachiyomi/data/track/suwayomi/ServerChapterSelection.kt) now rejects an ambiguous batch before either mutation. It cannot select a specific edition until there is a reliable mapping from local chapters to remote IDs.

Read marks and bookmarks still apply across editions with the same number. Previously, a successful partial response could clear pending changes for absent chapters. Only matched numbers are now acknowledged after a successful update. Tests use a decoded GraphQL data fixture and check duplicate, missing and unchanged chapters. No live server mutations were performed.

### Overlapping reading-session backups

Resuming a chapter can extend a session while keeping its original start time. The original insert ignored later snapshots with that key. In SQLite, importing a 1,000 ms incomplete session followed by its 5,000 ms completed version left the original one-page record unchanged.

[Restore SQL](data/src/commonMain/sqldelight/tachiyomi/data/reading_sessions.sq) now keeps the largest end time, duration and page count, preserves completion and retains the row ID. The policy treats snapshots as cumulative. A shorter backup cannot undo recorded progress. [SQLite tests](tools/test_reading_sessions.py) run migration 31 and the restore statements in both orders, including repeated imports and distinct identities. The tests do not exercise Android backup file decoding.

## Performance and structure

[Chapter rows](app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaChapterRows.kt) share one download index per refresh. Matching a queue of Q downloads to C chapters now takes O(Q + C) expected work and O(Q) extra space, replacing repeated linear searches. The first matching queue entry still wins. The server polling loop, goal controls and day-session dialog now live in separate files.

The latest-session SQL query uses a temporary sort. To assess a potential index, desktop SQLite held 10,000 synthetic rows for one series, evenly divided between chapters. Each timing is the best of three runs of 1,000 lookups for the same chapter, in memory.

| Sessions per chapter | Current schema | With index on source, series, chapter and descending end time |
| ---: | ---: | ---: |
| 1 | 3.12 ms | 2.63 ms |
| 10 | 6.21 ms | 2.30 ms |
| 100 | 29.90 ms | 2.19 ms |
| 1,000 | 249.21 ms | 3.13 ms |

At ten sessions per chapter the index added 176,128 bytes and saved about four microseconds per lookup. No index or migration was added. These synthetic measurements do not predict phone performance.

## Verification

The original suite had 161 passing tests. The follow-up suite has 168 JVM tests and three SQLite checks. See [the contributor instructions](CONTRIBUTING.md#pull-requests) for commands. Android UI, installed APK behaviour and live server compatibility still need device testing.
