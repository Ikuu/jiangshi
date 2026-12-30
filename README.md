<div align="center">

<img src=".github/assets/icon.svg" alt="" width="128">

# Jiangshi

A manga and comic reader for Android, made for people who run their own server.

[![Latest release](https://img.shields.io/github/v/release/Ikuu/jiangshi?label=release&color=33415E)](https://github.com/Ikuu/jiangshi/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-33415E)
[![Licence](https://img.shields.io/badge/licence-Apache%202.0-33415E)](LICENSE)

[Download](https://github.com/Ikuu/jiangshi/releases/latest) · [Changelog](CHANGELOG.md) · [Report a bug](https://github.com/Ikuu/jiangshi/issues)

</div>

Jiangshi is a fork of [Yōkai](https://github.com/null2264/yokai), reshaped around how I like to read. It adds close syncing with Kavita, Suwayomi and Komga, and detailed statistics about your reading. The reader, library, trackers and extensions come from Yōkai, J2K and Tachiyomi/Mihon.

It's a personal project with defaults that suit my taste. If the changes below aren't for you, Yōkai is the better fit. The two install side by side.

A *jiangshi* (僵尸) is the hopping vampire of Chinese folklore, held in check by a paper talisman stuck to its forehead.

## Features

### Your servers

| | Kavita | Suwayomi | Komga |
| --- | :---: | :---: | :---: |
| Sends each chapter you mark read or unread | ✓ | ✓ | ✓ |
| Brings in chapters read elsewhere | ✓ | ✓ | Up to the first unread one |
| Page reached, both ways | ✓ | ✓ | |
| Bookmarked chapters | | ✓ | |
| Bookmarked pages, both ways | ✓ | | |
| Volumes with page counts and progress | ✓ | | |
| On Deck and Want to Read | ✓ | | |
| Reading lists, read straight through across series | ✓ | | |
| Download chapters on the server | | ✓ | |

Changes made while a server can't be reached are sent later. **Settings → Tracking** shows what's waiting. It also checks Kavita and Suwayomi and explains why one won't connect.

- **Linked series**: link a Kavita series with the same one on Suwayomi, and reading either marks both.
- **Unified series**: read a linked pair as one list. Jiangshi carries on with the edition you started, then prefers Kavita and fills gaps from Suwayomi. **Other editions** switches copies.
- **Comics**: series from a Kavita comic library count as comics, with issues and volumes named properly.

### Your reading

- **Statistics**: time read, chapters, pages, streaks, a reading calendar, top genres and most read series, with month and year reviews.
- **Goals and milestones**: a daily, weekly, monthly or yearly goal, with optional streak reminders and a weekly recap.
- **Reading challenges** — Set yearly targets under **Reading goals** in the ⋮ menu for series finished, backlog chapters read and different genres explored. Pick any combination and keep your usual reading goal.
- **Reading journey** — Tap the reading time on a series page to see each day you read it. Switch to highlights for your first recorded visit, binges, breaks of a week or more, rereads and finishing the series.
- **Habits and personal bests**: how long you usually read for, your favourite hour, your longest binge and more.
- **Time left**: estimates for the chapter you're on and the rest of the series, based on your own pace.
- **Read next**, in the ⋮ menu: pick 5 to 60 minutes and get next chapters that fit.
- **Trip pack**, also under **Read next**: pick 1 to 8 hours, such as for a flight, and download about that much of what you're reading.
- **Backlog**: how your unread count has changed over the last 30 days.

### Finding your place

- **Library health** — Open the ⋮ menu to find possible chapter gaps, unlinked editions with the same title, missing sources, empty series, quiet ongoing series and failed downloads. Choose **Check downloads** to inspect files on this device.
- **Smart shelves**: series that are nearly finished, paused halfway, ready to binge or untouched for six months.
- **Favourite pages**: save single pages while reading and browse them later. Tap one to go back to that spot. Backups include which pages they are, but not their images.
- **Previously on…**: look back at the last few pages you read, without changing your progress.
- **Panel by panel view**: double tap a panel to zoom in on it, then tap to go from one to the next. Off by default, and best on pages with straight gaps between panels.
- **Reading mode per source**: for example, webtoon for one source and right to left for another.

### Private by default

- **No telemetry**: Firebase, Crashlytics and analytics are removed.
- **Incognito mode**: reading saves no history, progress or statistics, and updates no servers or trackers. Chapters you mark by hand still sync.

<details>
<summary><b>How some of these work</b></summary>

- **Unified series** has one row for each chapter number, and a read mark on either side counts. Whole volumes, specials and entries without a number are listed separately, since the app can't tell which chapters a volume contains. Downloads and page positions stay with their own edition.
- **Smart shelves**: *Nearly finished* is a started series that has finished publishing, with one to three chapters left. *Paused halfway* is 25–75% read and untouched for 30 days. *Ready to binge* needs five unread chapters.
- **Library health** uses local records. It flags gaps between whole chapter numbers and ongoing series with no chapters added in six months. The optional file check looks for missing cached downloads and a recognisable image header in each downloaded chapter. It can miss damage to individual pages. Nothing is deleted or repaired automatically.
- **Reading challenges** start over each January. The backlog counts chapters already in your library before January that you first finished in a recorded session this year. Different translations with the same chapter number count once. Finishing a chapter counts each genre on its series once for the year.
- **Sittings** group reading across chapters, allowing breaks of up to 15 minutes. A binge is two or more chapters of one series in a row in one sitting.
- **Reading time** is recorded per session, and long gaps between page turns are capped. It's kept apart from history, so clearing history doesn't clear it. Tap a day in the calendar to delete a wrong session.
- **Estimates** need 50 pages read for time per page, or three finished chapters for time per chapter.

</details>

## Installing

Download an APK from the [latest release](https://github.com/Ikuu/jiangshi/releases/latest). Jiangshi offers new versions itself after that.

| APK | For |
| --- | --- |
| `arm64-v8a` | Almost all phones and tablets from the last several years |
| `armeabi-v7a` | Older 32-bit phones and some Android TV boxes |
| `x86_64`, `x86` | Chromebooks, emulators and x86 devices |
| `universal` | Any device. It's larger, so use it if you're not sure |

**Coming from Yōkai?** Create a backup there and restore it in Jiangshi.

**Logging in to trackers:** MyAnimeList, AniList, Shikimori and Bangumi logins still use Yōkai's. If both apps are installed, Android asks which should finish the login. Pick Jiangshi.

### Backups

Jiangshi backs up automatically once a day, unless you've chosen otherwise in **Settings → Data and storage**. Android won't install an older version over a newer one, so a backup is also the only way back.

To move linked series to another device, include library entries and tracking in the backup, and restore it with the same sources and servers. Include all read series too if a linked one isn't in your library. This needs a backup made with 1.13.0 or later.

## Building

```sh
./gradlew assembleDebug             # debug build, installs alongside the release
./gradlew assembleStandardRelease   # release build, unsigned without a key
```

[CONTRIBUTING.md](CONTRIBUTING.md) covers pull requests, signing, releases and syncing with Yōkai.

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
