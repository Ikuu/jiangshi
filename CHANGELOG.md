# Changelog

All notable changes to Jiangshi are listed here. Each release's notes are also on its GitHub release page, and the in-app updater shows them.

## [Unreleased]

## [1.18.1] - 2027-01-01

### Fixes
- Adding an extension repo works again for repos that no longer have a `repo.json` file. They were turned down as an invalid URL.

## [1.18.0] - 2026-12-30

### Additions
- **Statistics** compares your time read with the period before, such as “40m more than the previous 7 days”.
- Tap a day in the **Time read per day** chart to see its sessions, as you already could in the calendar.
- Tap a genre, status or source in **Statistics** to see the series behind it.

### Changes
- **Read next** in the ⋮ menu is the new place for **What can I read?**, **Trip pack** and the series you haven’t opened in 30 days. They used to be in **Statistics**.
- **Reading goals** in the ⋮ menu is the new place for your reading goal and yearly challenges, also from **Statistics**. Your goal and targets are kept.
- **Statistics** is shorter and easier to look through. Your library’s figures have their own tab, time of day and day of week share a card, and long lists start with five rows. The session count, average session and the period’s longest session are gone, as **Reading habits** and **Personal bests** cover much the same. Your longest streak is under **Personal bests**.
- **Unread chapters over time** is a line that shows small changes, and **Top genres** says how many series each genre covers. **Most read** leaves out series read for under a minute.

### Fixes
- **By type** says how long comics take you per issue, instead of per chapter.

## [1.17.2] - 2026-12-30

### Fixes
- The reader no longer crashes on an AVIF or HEIF page that was only partly sent by the server. The page shows an error instead, and **Retry** downloads it again if you’re streaming the chapter.

## [1.17.1] - 2026-12-29

### Fixes
- Page numbers beside the reader's slider stay on one line in chapters with 1,000 pages or more, and when showing two pages at once.

## [1.17.0] - 2026-12-29

### Additions
- **Library health** in the ⋮ menu flags gaps in chapter numbering, possible duplicate editions, missing sources, empty series, ongoing series with no additions for six months and download errors. Tap a result to open the series or **Check downloads** to inspect files on your device.
- **Reading journey** opens when you tap the reading time on a series page. Follow your reading day by day or show highlights such as binges, rereads, returning after a break and finishing the series.
- In **Statistics → Reading challenges**, set yearly targets for finishing series, reading chapters from your backlog and exploring different genres.

## [1.16.0] - 2026-12-27

### Additions
- **Panel by panel view** for paged reading, handy on a phone. Turn it on in **Settings → Reader**, then double tap a panel to zoom in on it. Tap to go from panel to panel and on to the next page, and double tap the middle to leave. It works best when there are straight gaps between panels, and shows the whole page when it can’t find any.
- **Favourite pages**: press and hold a page while reading to save it. Find them all under **Favourite pages** in the ⋮ menu, and tap one to go back to that spot. Pages from Kavita are kept the same as your bookmarks there, both ways.
- **Trip pack** in **Statistics**: pick 1 to 8 hours, and Jiangshi downloads about that much of what you’re reading, based on your own pace.
- **Reading lists** from Kavita, for crossovers and events. Open them from the Kavita source in **Browse**. The list shows what you’ve read, and at the end of a series’ part the reader offers the next one on the list, whichever series it’s from.

### Fixes
- A chapter that once failed to open from Kavita no longer keeps showing “The image couldn’t be loaded” until you download it. The reader was saving the broken page list and using it again each time.
- A chapter is no longer marked read, in the app or on your server, when its last page couldn’t be loaded.
- **Retry** asks the source for the chapter’s pages again, so a chapter that failed to open can load without closing it.
- Fixed a crash when a chapter has fewer pages than when you last read it.
- Fixed a crash when showing covers of related Kavita series you haven’t opened in Jiangshi yet.

## [1.15.1] - 2026-12-22

### Changes
- **Settings → Appearance** shows the app icons to choose from, instead of only their names. It also warns that changing the icon can remove Jiangshi from your home screen.

### Fixes
- Reading a chapter in a linked series moves the other series’ tracking number on straight away, instead of when you next refresh it.

## [1.15.0] - 2026-12-22

### Additions
- Komga gets each chapter you mark read or unread, so skipped chapters stay unread there. Before, it was only told how far you’d read. This applies to series tracked with Komga, and changes made while it can’t be reached are sent later.

### Changes
- Jiangshi has its own icon: a jiangshi with a talisman on its face, in two colours. The blue, orange and gray icons match it, and all of them now support themed icons.
- New installs back up automatically once a day. If you’ve never chosen a backup frequency, this also turns it on for you. You can change it in **Settings → Data and storage**.
- **Mark as read** in the library also updates trackers when **Update tracking when marked as read** is on, as it already did in a series.
- What’s waiting to sync and which series are linked are now kept in the app’s database. They’re moved over the first time they’re needed. Make a backup before updating, as going back to an older version isn’t supported.

### Fixes
- An automatic backup that fails now shows a notification, instead of failing silently.
- Kavita series made up of whole volumes show how many you’ve read in tracking, instead of 0.

## [1.14.2] - 2026-12-22

### Fixes
- Filtering a series’ chapters no longer changes the progress sent to Kavita or Komga. Before, showing only read chapters could mark skipped ones read, and showing only unread chapters could reset the tracker’s progress in the app.
- Syncing with Kavita or Komga no longer moves the tracker’s progress back or marks chapters without a number read. It also skips the update when nothing has changed.
- Adding a Suwayomi series to the library or its tracker no longer marks every chapter before the last one opened on the server read.
- Finishing a chapter after skipping some, or marking one read, no longer marks the skipped chapters read on Kavita or Suwayomi. Refreshing a series no longer marks them read in the app either.
- Incognito mode no longer saves reading progress or updates trackers for series with a tracker. It already left other series alone.
- Saving or sharing two pages at once works the first time, instead of doing nothing until a single page had been saved or shared.
- Library updates no longer miss series or results when several sources update at once or a category is added partway through.
- Clearing the database also clears what was waiting to sync for the series it removes, so it can’t end up on a different series.
- **Previously on…** shows JPEG XL pages, and AVIF pages on older versions of Android.
- Kavita series made up of whole volumes show how many there are in tracking, instead of none.
- Other apps can no longer turn off incognito mode.
- Verbose logging no longer writes API keys from cover addresses, such as Kavita’s, to the system log.
- The **Picture saved** notification appears again after saving a page.
- **Mark as read** in a new chapters notification now reaches Suwayomi and Kavita, so the next sync doesn’t undo it.
- Kavita signs in again after a timeout, an expired sign-in or a new API key, without restarting the app. A server that’s down no longer stops your other Kavita servers syncing.

## [1.14.1] - 2026-12-21

### Fixes
- **Previously on…** now uses the same reading mode as the reader, including source and global defaults. Swipe right to advance in right-to-left manga, left in left-to-right comics, or up in vertical modes. The preview also follows your double-page and split-page settings.

## [1.14.0] - 2026-12-21

### Additions
- Open **Unified series** from either linked series’ menu to see Kavita and Suwayomi chapters in one list. Jiangshi resumes the edition you started, then prefers Kavita and fills gaps from Suwayomi. Choose **Other editions** to switch copies. Tap **Read** between chapters to continue on the other server. Whole volumes and extras appear separately.
- In **More → Smart shelves**, find series that are nearly finished, paused halfway, ready to binge or last read at least six months ago.
- In Statistics, **Reading habits** shows your median sitting length, favourite reading hour and most frequently binged series for the selected period.
- **Personal bests** now includes your longest binge, most chapters of one series in a day, quickest recorded finish and longest span reading a series.
- **Previously on…** in the series menu lets you look back at up to three pages of the last chapter you visited without changing progress, history or statistics.

## [1.13.0] - 2026-12-16

### Additions
- In Statistics, choose 5, 15, 30 or 60 minutes under **What can I read?** to find up to three next chapters that fit. Jiangshi uses your reading pace, gives priority to chapters you’ve started and opens the series when you tap a suggestion.
- The reader menu estimates the time left after the page or spread on screen. The estimate stays hidden in incognito mode and until there’s enough reading history.
- Statistics shows how the number of unread chapters changed over the last 30 days. Month in review shows the counts for that month. The chart starts with your first library count after updating.

### Fixes
- Library updates now pass newly read Suwayomi chapters on to the linked Kavita series, even if you never open the series page.
- Failed read marks and bookmarks retry in the background when connected. Older retries respect newer edits. You can still retry or discard changes in Settings → Tracking → Waiting to send.
- Backups with library entries and tracking now identify linked series and pending updates by source and series URL. Restoring keeps existing links and only imports pending updates for newly restored series. Older backups used device-specific numbers for these settings, so you may need to link series again when moving devices with an older backup.

## [1.12.4] - 2026-12-15

### Fixes
- Switching chapters or quickly returning to the reader keeps the elapsed reading time with the right chapter. Late saves no longer move the last-read timestamp backwards.
- Dynamic category updates keep the full selection if Android restarts Jiangshi. Empty selections are ignored.
- Full library updates skip a series in any excluded category, even if it also belongs to an included one. Explicit category updates still use your selection.
- A failed library lookup no longer blocks future updates.
- Extension checks keep the last known status when a repository is unavailable and clear outdated badges when it returns.
- Automatic backups keep the previous copy until the new file has been saved and checked.
- Restoring backups keeps reading history with the correct series, avoids duplicating hidden chapters and preserves completed chapters, bookmarks and the furthest unfinished page.
- Importing the same history again no longer adds its reading time twice. Clearing history also clears its stored duration. Reading statistics remain separate.
- Grouped history and Recents show the latest visible chapter when a newer chapter belongs to an excluded group.
- Downloads report an error if the final rename fails. The app keeps the chapter pages if it cannot publish the CBZ.
- Legacy comic metadata imports preserve existing edits. Restoring the series editor handles a missing series.
- Opening a series from a shortcut or restoring its screen waits for the series and filters to load before sorting chapters. A deleted series now shows a message.
- Removing Suwayomi downloads stops if multiple editions share a selected chapter number. Missing chapters keep their pending read and bookmark changes for the next sync.
- Restoring overlapping backups keeps the most progress recorded for each reading session without counting the same time twice.

### Changes
- Bulk category edits save in batches without blocking the screen. Mixed selections stay unchanged.
- Backing up history uses a single query per series.
- Series pages look up queued downloads once per refresh and load tracking details off the main thread.

## [1.12.3] - 2026-12-14

### Changes
- Kavita series pages show volumes and what's been read on the server sooner, without waiting for Want to Read and Related series to load
- Statistics loads faster with a large library, and asks the Kavita server far less often while working out entry types and time left
- Finishing a chapter does less work in the background to check milestones, finished series and the streak reminder
- Fast scrolling the library no longer reads the database for each series the bubble passes, so it stays smooth when sorted by last read or date fetched
- Opening a series, coming back to it from the reader, starting a series from the library and dragging series between categories no longer wait on the database before the screen can respond. Coming back from the reader could freeze for up to a second
- The app no longer includes a Google Play Services library, along with other libraries, code, images and translations nothing used

## [1.12.2] - 2026-12-06

### Fixes
- Rotating back to portrait after a two-page spread stays on the page you were reading. Rotating to landscape on page 18 shows 17 and 18 together, and rotating back had gone to page 17

## [1.12.1] - 2026-12-02

### Changes
- Related series shows each series' cover, labelled with how it's related, such as Prequel or Sequel, with its title underneath, in place of a text list. A tick marks a series you've read on Kavita, and a bar along the bottom of the cover shows how far you've got in one you've started

## [1.12.0] - 2026-12-02

### Additions
- Kavita series list the series Kavita relates to them, such as sequels, prequels and spin-offs, from Related series in the series menu. Each says how it's related and whether you've started or read it on Kavita. Tap one to open it; it doesn't need to be in your library. The menu item shows when the series has any relations set on the server
- After the last chapter of a Kavita series with a sequel, the page between chapters offers the sequel, starting at its first chapter you haven't read in the app or on Kavita and at the page you reached there. Tap Read to carry on. A linked series with more chapters comes first, and a sequel you've already read on Kavita is skipped for the next one

### Fixes
- The streak reminder and weekly recap come at the time set. While the tablet was idle, Android could hold them back by an hour or more, so the streak reminder often came after you'd started reading, when it no longer applied, and didn't show at all

## [1.11.0] - 2026-11-26

### Additions
- Statistics counts the series you've read to the end: ones that have finished publishing, been completed or cancelled, with every chapter read. Each is dated by the day you finished the last chapter it needed. Finishing series is a milestone, from the first one on, and shows in Next up with the others. The Finished list on Statistics shows the series finished in the period you're looking at, and Year in review and Month in review count them. Series finished before reading time was recorded, in 1.5.0, aren't counted
- When you finish the last chapter of a series linked with one on the other server, the page between chapters offers the next unread chapter there, such as Suwayomi's newer chapters after the last Kavita volume. Tap Read to carry on in that series. It picks up after the furthest chapter read in either series. After a whole volume, it needs a chapter marked read on the other server to know where to pick up
- Month in review, like the year in review for a single month: time read compared with the month before, chapters, pages, series, days read and the longest streak, the busiest day, a chart of each day's reading, and the top series, genres and types. Open it from the Statistics page, next to the year in review, and use the arrows to step through the other months you read in

### Fixes
- A day only counts towards your reading streak once you've read for at least a minute that day. Before, any reading at all counted, so waking the tablet with a chapter still open after midnight kept the streak going. This covers the streak in Statistics, between chapters, in milestones and personal bests, and in Year in review. The streak reminder now waits for that minute before it goes away. Short reading still shows on the calendar and in your totals
- Year in review's top series name Kavita entries the way the Statistics page does, asking the server whether they're volumes, issues or chapters. A Kavita series read by volume had shown as issues or chapters, such as "0 issues read". Month in review does the same

## [1.10.0] - 2026-11-23

### Additions
- Statistics has a Milestones section with round numbers reached for chapters finished, hours read, pages read, series read and days in a row, each with the day it was reached. It also shows the next few to aim for, with how far along each is, and personal bests: the longest session, the most read and the most chapters in a day, and the longest streak
- An optional notification when you reach a milestone, in Settings → General under Reading reminders. Off by default. Milestones from before it's turned on aren't announced
- The page between chapters shows progress towards your reading goal, counting the chapter just finished, along with your streak and any milestone that chapter reached. When the goal is nearly met it says how much is left, such as "One more chapter to reach today's goal". For a goal in minutes, the series' pace says how many chapters that probably is. Turn it off in Settings → Reader with "Show reading goal between chapters"

## [1.9.0] - 2026-11-22

### Changes
- Statistics has its own tab in the navigation bar, next to Browse, in place of its item in the ⋮ menu. The streak reminder and weekly recap open it
- The Statistics reading calendar shows the last nine weeks as larger, numbered squares, with weekday and month names, so a day is easier to see and tap. Show more switches to the smaller squares going back further. Days with only a little reading stand out more from days without any
- A day's reading sessions show each series' cover, with the chapter, when and how long, the pages read, and a tick for a chapter finished. Tap one to open its series
- Linked series no longer need both series in your library. Linked series searches the other server for the series, so you can link to it there without adding it, or search again under the name it has there. Only series matching the search are listed, each marked In library or On Kavita (or Suwayomi). A linked series outside the library has its chapters fetched from its server when linking and when a chapter to mark isn't there yet, and Clear database keeps it while it's linked

### Fixes
- Reading the same chapter again within 15 minutes adds to its last reading session, instead of starting another. Turning the screen off, closing the tablet's cover, rotating, or going back a chapter and returning had split one sitting into many short sessions. The time and pages read are the same as before; sessions on different days are still kept apart

## [1.8.0] - 2026-11-22

### Additions
- Finishing a chapter from Suwayomi can have the server download the next unread ones, so they're ready there before you get to them. Choose how many in Settings → Downloads, under Download ahead. Off by default
- Tap a day in the Statistics reading calendar, then Sessions, to see each reading session that day, with when it started, how long it lasted and what was read. Delete one that's wrong, such as from a reader left open, and the stats are worked out again without it
- Settings → Tracking has a Server status section that checks each Kavita and Suwayomi server set up in their extensions. It says whether the server answered, which version it runs and, for Kavita, who you're signed in as. When something's wrong it says what in plain words, such as an address that can't be found, a server that didn't answer, or an API key or sign-in it didn't accept, and what to check. Tap a server to check it again
- A series in your library from both Kavita and Suwayomi can be linked from Linked series in the series menu, such as volumes on one and newer chapters on the other. Chapters marked read or unread in either are marked the same in the other, matched by chapter number, and sent on to its server, including chapters finished in the reader and ones found read on the server when the series opens. Linking brings the two into step, marking chapters read in either read in both. Whole volumes and specials are left out, as their numbers aren't chapter numbers
- An optional weekly recap, in Settings → General, sends a notification on the last evening of the week with the time read, chapters finished and days read, compared with the week before. Weeks start on the same day as on Statistics. Tapping it opens Statistics

### Changes
- The streak reminder setting is now under Reading reminders in Settings → General, with the weekly recap

## [1.7.0] - 2026-11-22

### Additions
- Bookmarks on Suwayomi series stay in step with the server, in both directions, like read status. The first time a series syncs, chapters bookmarked on either side end up bookmarked on both. Bookmarks that can't be sent, such as while offline, are kept, sent on the next sync and listed in Waiting to send
- Suwayomi series can download chapters on the server. Long-press a chapter or volume to download it on the server or remove it, or use Server downloads in the series menu for all unread chapters or to remove read ones. Chapter rows say when a chapter is on the server, queued there or downloading, and follow the server's progress
- Browsing a Kavita source has a Want to Read button next to On Deck, listing the series on your Want to Read list on the server. Long-press a series there to take it off. Kavita series pages can add a series to Want to Read or remove it from their menu. On phones, the browse buttons other than the selected one show only their icon, so they all fit
- Statistics can track a reading goal, such as 20 chapters a week or 30 minutes a day, with progress for the current day, week, month or year and whether you're on track
- Statistics warns when you haven't read yet today and your streak would end
- An optional streak reminder, in Settings → General, sends a notification in the evening if you have a reading streak going and haven't read yet that day. Choose a time from 5pm to 11pm, 8pm by default. The notification shows emoji that grow with the streak, opens Statistics when tapped, and goes away once you read. The same emoji show next to the current streak on Statistics
- A year in review for each year you've read in: time read compared with the year before, chapters, pages, new series, days read, longest streak, busiest month and day, favourite time of day, top series and genres, and comics, manga and webtoons compared
- Series pages say roughly how long the unread chapters would take at your pace. It goes by pages wherever their number is known, such as for Kavita series, so a long volume counts for more than a single issue. The pace comes from the series' own reading once there's enough of it, and from series like it before that. Tap the reading line to see each day you read the series, for how long and which chapters

### Changes
- Statistics' Time to clear unread goes by each series' own pace where it has one, and by pages wherever their number is known, such as for Kavita series. Long volumes no longer count the same as single issues
- Suwayomi tracking and sync read the per-user fields on servers with user accounts, which replace older fields Suwayomi has deprecated, and still work with servers from before user accounts

## [1.6.0] - 2026-11-19

### Additions
- Kavita series send the page you reach to the server as you read, so Kavita's reader picks up where you left off. Finishing a chapter marks it read on Kavita, including series outside the library or not linked to the tracker. Reading in incognito mode isn't sent
- Library updates bring in chapters read on a Suwayomi server, so unread counts stay current without opening each series. This includes series the update restrictions skip, as it only asks your own server
- Browsing a Kavita source has an On Deck button next to Popular and Latest, listing the series you're partway through on the server, most recently read first. EPUBs are left out, as they can't be opened. Long-press a series there to take it off On Deck
- Settings → Tracking shows updates still waiting to reach a tracker, Kavita or Suwayomi, such as ones made offline. Send them now and see whether they went through, or discard any that never will

### Changes
- Less space above the large title on screens like Library, when "Expanded toolbar" is on
- Marking Suwayomi chapters read or unread reaches the server whatever "Update tracking when marked as read" is set to, and finishing a chapter in the reader marks it read there. The server's own trackers are still only updated as your tracking settings say
- Chapters marked unread on a Suwayomi server go back to unread in the app for any series, not only those linked to the tracker. The first time a series syncs on this version, chapters read in the app but not on the server are sent to it, so they aren't undone. Marks that can't be sent, such as while offline, are kept and sent on the next sync

### Bug Fixes
- Fixed finished Kavita chapters marked unread turning back to read the next time the series was opened. Marking chapters read or unread now reaches the server from the series page, the library, Recents and the reader. Marks that can't be sent, such as while offline, are kept and sent before the series next syncs

## [1.5.0] - 2026-11-19

### Additions
- A new Statistics page about your reading: time read, chapters and pages, streaks, time per day or month, a reading calendar, when you read, most read series with the issues, chapters or volumes read, top genres, and comics, manga and webtoons compared. A Library section shows unread chapters, roughly how long they'd take at your pace, and series not opened in 30 days
- Reading time is recorded from this version on, per session, with gaps over 5 minutes without a page turn capped so a reader left open doesn't count. Incognito reading isn't recorded. Stats are kept apart from history, so clearing history doesn't clear them, and they're included in backups with history
- Each series page shows how long you've spent reading it, over how many sessions, and when you first and last read it. The line appears once the series has been read on this version or later

### Other
- The old statistics page and its detailed breakdown are removed

## [1.4.0] - 2026-11-15

### Additions
- The Suwayomi tracker in the tracking sheet lists the trackers linked to the series on the server, with their status and last chapter read. Trackers behind the server or signed out there are marked in red

### Bug Fixes
- Fixed Suwayomi tracking failing with "Unauthorized" on servers that use UI Login. Tracking now signs in the same way as the Suwayomi extension
- The skipped updates notification says why series were skipped, and tapping it opens the list of skipped series in place of a help page that no longer exists

## [1.3.1] - 2026-11-08

### Bug Fixes
- Fixed chapters marked unread on a Suwayomi server staying read in the app. This applies to series linked to the Suwayomi tracker with "Update tracking when marked as read" on
- Library updates no longer change read status for Suwayomi series, which could undo chapters marked unread on the server. It syncs when a series is opened or refreshed

## [1.3.0] - 2026-11-08

### Additions
- Suwayomi series bring in chapters read and the page you reached on the server when opened, and send your page back as you read. Marking chapters read or unread reaches the server too, with "Update tracking when marked as read" on

## [1.2.1] - 2026-11-08

### Bug Fixes
- Fixed "The image couldn't be loaded" when rotating to landscape on AVIF pages, on devices whose system decoder can't read them
- Fixed Suwayomi tracking failing with HTTP 404 on servers that no longer have the REST API. Progress still reaches any trackers linked on the server

## [1.2.0] - 2026-10-29

### Additions
- Tap a volume row to collapse or expand its chapters. Long-press still opens the volume's menu. Fully read volumes start collapsed, and each series remembers the volumes you open or close
- Series whose tags and source don't set a reading mode switch to long strip when their pages turn out to be webtoon slices, with art that carries on from one page into the next. Separately drawn pages stay in paged mode

### Bug Fixes
- Fixed Kavita series outside the library showing every chapter as unread. Opening a Kavita series now brings in what you've read on the server, and partly read chapters pick up at the page you reached

## [1.1.0] - 2026-10-28

### Additions
- Kavita series show a row for each volume above its chapters, using the volumes on the Kavita server. Other sources use "Vol. 2" in chapter names. Comics whose volumes are years (1998, 2025) stay a flat list
- The chapter count says what the entries are, like "3 volumes · 7 chapters" or "25 issues"
- Volume rows show how many of their chapters are read. Long-press one to download, mark as read or unread, or remove downloads for the whole volume
- Chapters whose names don't include their number get it in front, like `#24 · Part 6` for comics or `Ch. 24 · …` for manga
- Kavita chapters show their page count, and "Page 5 of 24" while partly read, in place of the "Chapter"/"Volume" label

### Changes
- The library's series type filter only offers the types in your library, and hides when there's only one. Webtoon gets its own button instead of sharing Manhwa's
- Kavita series in a comic library count as comics everywhere, including the library filter and search. The library looks up each series' library type once in the background and remembers it
- Series in a Kavita comic library, or with comic issues, say "About this comic" instead of "About this manga"
- Range download and mark as read count only chapters, not volume rows

### Bug Fixes
- Fixed tracking updates made offline, or before a VPN connects, being lost. They stay queued and are retried, and rereading an earlier chapter offline no longer lowers a pending update

## [1.0.0] - 2026-10-25

The first release of Jiangshi.

### Additions
- Added a default reading mode per source, set in the source's extension settings. Sources without one use the global default
- Added APKs for armeabi-v7a, x86 and x86_64 alongside arm64-v8a, plus a universal APK that runs on any device
- The in-app updater checks Jiangshi's GitHub releases and shows Jiangshi's release notes

### Changes
- New name, icons and application ID, so Jiangshi installs alongside Yōkai
- Removed Firebase, Crashlytics and analytics from the app, along with the crash report toggle. Jiangshi sends no telemetry
- Tracker requests identify as Jiangshi in their User-Agent
- The About screen drops Yōkai's community links and changelog, and shows which Yōkai release the build is based on

### Bug Fixes
- Fixed the reader going back a page when rotating into double page mode, including when the current page turns out to be a spread
- Fixed rotating the device reopening the previously viewed page instead of the current one, including in incognito mode
- Fixed Suwayomi tracking with newer servers that leave `meta` out of their responses
