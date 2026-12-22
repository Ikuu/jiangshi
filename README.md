# Jiangshi

A manga and comic reader for Android, forked from [Yōkai](https://github.com/null2264/yokai) and reshaped around how I like to read.

Jiangshi is maintained independently. Its shared history with Yōkai runs through [843a59b20](https://github.com/null2264/yokai/commit/843a59b20). Jiangshi keeps the database migrations from that point and adds its own for reading statistics. You can import a Yōkai backup without replacing the Yōkai app.

The changes on top of Yōkai are the ones I wanted: features for my own setup, like reading comics from a Kavita server, and defaults that suit my taste. They aren't meant to suit everyone, so if a change below isn't for you, Yōkai is the better fit.

## Changes from Yōkai

* **Unified series** — Link a Kavita series to its Suwayomi counterpart under **Linked series**, then open **Unified series** from either series’ menu. Each chapter number has one row. Jiangshi prefers a partly read edition, then Kavita, and fills gaps from Suwayomi. **Other editions** lets you pick a different copy. A read mark on either side counts in the list. Whole volumes, specials and entries without chapter numbers appear separately because the app can't tell which chapters a volume contains. Tap **Read** between chapters to cross to the other server. Downloads and page positions stay with their original edition.
* **Smart shelves** — Open **More → Smart shelves** for live views of your library. Nearly finished shows started series that have finished publishing with one to three chapters left. Paused halfway covers 25–75% read after 30 days away. Ready to binge needs five unread chapters. Six months away shows series with something left to read. Shelves leave your categories alone.
* **Previously on…** — Open the series menu to preview up to three pages ending at your saved position in the last chapter you visited. Swipe right to advance in right-to-left mode, left in left-to-right mode or up in vertical modes. The preview follows the reader’s page layout, uses local reading history, stays hidden in incognito mode and leaves progress and reading time alone.
* **Reading habits and personal bests** — Statistics groups reading across chapters into sittings, allowing breaks of up to 15 minutes. The median counts active time. Finishing at least two different chapters of one series in a row in a sitting counts as a binge. Habits follow the selected period. Personal bests use all recorded sessions, including the time from a series’ first recorded session to its first finish and the calendar days from its first to last reading day, inclusive.
* **Per-source reading mode**: set a default reading mode for each source in its extension settings. Sources without one use the global default.
* **No telemetry**: Firebase, Crashlytics and analytics are removed from the build, along with the crash report toggle. Builds don't need a `google-services.json`.
* **Updater**: checks Jiangshi's GitHub releases instead of Yōkai's, and shows Jiangshi's release notes. Debug builds don't check.
* **Kavita volumes and comics**: Kavita series show which chapters belong to each volume, with page counts and per-volume progress. Series from a Kavita comic library count as comics, both on their page and in the library's type filter, which only offers the types your library has. The chapter count names volumes, chapters and issues separately. Chapters read and pages reached stay in step with the server, in both directions.
* **Reading stats**: Statistics has its own tab next to Browse, and is about your reading rather than your library: time read, chapters and pages, streaks, time per day or month, a reading calendar, when you read, most read series, top genres, and comics, manga and webtoons compared, with a short library section at the end. A reading goal shows progress through the day, week, month or year, an optional evening reminder helps keep a streak going, an optional weekly recap compares each week with the one before, and a year in review sums up each year. Milestones mark round numbers such as your 1,000th chapter, with an optional notification, alongside personal bests. The page between chapters shows how close the goal is, your streak and any milestone just reached. Tapping a day in the reading calendar lists its sessions, so a wrong one, such as from a reader left open, can be deleted. Each series page shows the time spent reading it, roughly how long its unread chapters would take, and a day-by-day reading history. Time is recorded per session from 1.5.0 on, with long gaps between page turns capped, and kept apart from history so clearing history doesn't clear it. Stats are included in backups with history.
* **Reading time and suggestions**: open the reader menu for an estimate of the time left in the chapter. In Statistics, choose a time under What can I read? to see next chapters that fit. Estimates use the series’ own pace when possible, then similar reading and finally your overall pace. Jiangshi needs 50 pages to estimate time per page or three finished chapters to estimate time per chapter.
* **Backlog**: the library and Statistics record the latest unread count on days you visit them or run a chapter update. Statistics charts the last 30 days, and Month in review charts that month. Days without a count are omitted. App settings backups include these counts.
* **Suwayomi tracking**: uses GraphQL, so it works with newer Suwayomi servers that no longer have the REST API. Chapters read, bookmarks and pages reached stay in step with the server, and library updates bring in what was read there. Series pages can download chapters on the server and show which ones it has, and finishing a chapter can have the server download the next few. A series on both Kavita and Suwayomi can be linked, so reading one marks the same chapters in the other. Settings → Tracking checks each server and explains in plain words why one can't be reached or won't sign in. Browsing a Kavita source has On Deck and Want to Read lists from the server, and Kavita series pages can add a series to Want to Read.
* **Tracker User-Agent**: trackers see requests as coming from `Ikuu/jiangshi`, not Yōkai.
* **Rotation in double page mode**: rotating the device no longer jumps back a page, including when the current page becomes part of a spread.
* **Branding**: new name, icons and application IDs (`.jiangshi`, `.debugJiangshi`, `.nightlyJiangshi`), so it installs alongside Yōkai.
* **Trimmed About screen**: Yōkai's community links and changelog sheet are removed. The version line shows which Yōkai release the build is based on.

Everything else, including the reader, trackers, library, backups and extensions, comes from Yōkai, J2K and Tachiyomi/Mihon.

Tracker logins for MyAnimeList, AniList, Shikimori and Bangumi still use Yōkai's OAuth apps and the `yokai://` callback. If Yōkai is installed too, Android asks which app should finish the login; pick Jiangshi.

## Installing

Download an APK from the [latest release](https://github.com/Ikuu/jiangshi/releases/latest):

| APK | For |
| --- | --- |
| `jiangshi-v<version>-arm64-v8a.apk` | Almost all phones and tablets from the last several years |
| `jiangshi-v<version>-armeabi-v7a.apk` | Older 32-bit phones and some Android TV boxes |
| `jiangshi-v<version>-x86_64.apk`, `-x86.apk` | Chromebooks, emulators and x86 devices |
| `jiangshi-v<version>-universal.apk` | Any device. Larger, use it if you're not sure |

Jiangshi installs alongside Yōkai. To move your library over, create a backup in Yōkai and restore it in Jiangshi. Once installed, Jiangshi offers new releases itself.

*Requires Android 8.0 or higher.*

### Moving linked series to another device

Create a backup with Jiangshi 1.13.0 or later and include library entries and tracking. Include all read series to keep links outside the library, even if the other series hasn’t been read yet. Restore onto the same sources and servers. Jiangshi keeps existing links on the destination and imports queued changes only for newly restored series. Older backups can’t reliably identify these links or queued changes, so Jiangshi skips those settings. Upgrading in place keeps your existing links.

## Building

```sh
./gradlew assembleDebug      # debug build
./gradlew assembleRelease    # signed release build
```

Release builds are signed with a key configured in `~/.gradle/gradle.properties`. Keep these values out of the repo:

```properties
JIANGSHI_STORE_FILE=/path/to/keystore.jks
JIANGSHI_STORE_PASSWORD=...
JIANGSHI_KEY_ALIAS=...
JIANGSHI_KEY_PASSWORD=...
```

If these aren't set, the release build is left unsigned.

## Releasing

Pushing a tag like `jiangshi-v1.0.1` runs `.github/workflows/release.yml`. It builds signed release APKs for each ABI plus a universal APK and attaches them to a GitHub release, which the in-app updater then offers. The tag has to match `jiangshiVersion`, so bump that first. Tags have the `jiangshi-` prefix because the fork also has Yōkai's tags, and Yōkai's history already includes `v0.x` tags.

The release notes are what the updater shows as the changelog. To write them yourself, put them in `CHANGELOG.md` style Markdown in a file and use it as an annotated tag's message. `--cleanup=verbatim` stops git from dropping the `#` heading lines:

```sh
git tag -a jiangshi-v1.0.1 --cleanup=verbatim -F notes.md
git push origin jiangshi-v1.0.1
```

Add the same notes to `CHANGELOG.md`.

With a plain tag, the notes list Jiangshi's commits since the previous release, leaving out merges from Yōkai and `docs`, `ci`, `chore`, `style`, `test` and `refactor` commits.

The workflow needs these repository secrets:

* `JIANGSHI_STORE_BASE64`: the keystore, base64-encoded (`base64 -w0 keystore.jks`)
* `JIANGSHI_STORE_PASSWORD`, `JIANGSHI_KEY_ALIAS`, `JIANGSHI_KEY_PASSWORD`

The R8 mapping is kept as a workflow artifact for deobfuscating stack traces. Pull requests get a build and unit test run from `build_check.yml`.

## Versioning

`versionName` is Jiangshi's own version (`jiangshiVersion` in `app/build.gradle.kts`). `versionCode` comes from it, such as 11500 for 1.15.0, so Android won't install an older release over a newer one. `upstreamVersionCode` is Yōkai's own, which decides which of its migrations run: update it with `_versionName` when syncing. Jiangshi's migrations go in `jiangshiMigrations`, numbered by its `versionCode`.

## Syncing with Yōkai

This repo is a GitHub fork of Yōkai. Jiangshi's changes live on `main`, and `master` is Yōkai's branch.

```sh
git remote add upstream https://github.com/null2264/yokai.git   # once
git fetch upstream
git merge upstream/master
```

Jiangshi adds one database migration of its own, `31.sqm`, which creates the `reading_sessions` table. If Yōkai adds its own `31.sqm` or later, its number will clash with Jiangshi's, and Jiangshi installs are already past 31 so they'd never run it. Move Yōkai's change into a new migration numbered after Jiangshi's last one.

Yōkai's release and mirror workflows, Renovate config, funding links and issue templates are deleted on `main`. If a merge reports a modify/delete conflict on one of them, keep it deleted with `git rm <file>`. Yōkai's `master` still has those workflows, so don't push it to the fork, or disable them in the Actions tab first if you do.

## AI disclosure

Jiangshi is AI-assisted. Its changes on top of Yōkai, including code, documentation and the release workflow, were written with [Claude Code](https://claude.com/claude-code). I'm a software developer, but not a Kotlin or Android developer: I direct the changes, decide what goes in, and test them on my own devices. Most of the app is Yōkai, J2K and Tachiyomi/Mihon code, which this doesn't apply to.

If something looks wrong, please [open an issue](https://github.com/Ikuu/jiangshi/issues). See [CONTRIBUTING.md](CONTRIBUTING.md).

## Disclaimer

The developer(s) of this application have no affiliation with the content providers available, and this application hosts zero content.

## License

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 null2264
Copyright © 2026 Ikuu

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>
