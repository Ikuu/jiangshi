# Contributing to Jiangshi

Jiangshi is a small, personal project. Bug reports, suggestions and pull requests are welcome, but there's no guarantee a feature request will be picked up.

## Reporting a bug

[Open an issue](https://github.com/Ikuu/jiangshi/issues/new) and include:

* The Jiangshi version, from **Settings → About**
* Your device, its Android version, and which APK you installed (for example `arm64-v8a` or `universal`)
* The steps that trigger the bug, what you expected, and what happened instead
* For problems with a particular series, the source and extension it comes from

Screenshots or a screen recording help a lot for reader issues.

## Pull requests

1. Branch from `main` and keep each pull request to one change.
2. Match the surrounding code's style. `ktlintCodeStyle.xml` can be imported into Android Studio as the code style.
3. Build and test before opening the pull request:

   ```sh
   python3 -m unittest discover -s tools
   ./gradlew assembleStandardRelease
   ./gradlew testReleaseUnitTest testStandardReleaseUnitTest
   ```

   Pull requests run the same build and tests in CI.
4. Write commit messages in the [Conventional Commits](https://www.conventionalcommits.org/) style used in the history, for example `fix: Stop reader going back a page when rotating`. Release notes are written from these, so describe the change from a user's point of view where you can.

Don't commit signing keys, keystore passwords or `google-services.json`.

## Signing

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

The R8 mapping is kept as a workflow artifact for deobfuscating stack traces. Pull requests get a build and unit test run from `build_check.yml`, and pushes to `main` get a unit test run from `test_main.yml`.

## Versioning

`versionName` is Jiangshi's own version (`jiangshiVersion` in `app/build.gradle.kts`). `versionCode` comes from it, such as 11500 for 1.15.0, so Android won't install an older release over a newer one. `upstreamVersionCode` is Yōkai's own, which decides which of its migrations run: update it with `_versionName` when syncing. Jiangshi's migrations go in `jiangshiMigrations`, numbered by its `versionCode`.

## Syncing with Yōkai

This repo is a GitHub fork of Yōkai. Jiangshi's changes live on `main`, and `master` is Yōkai's branch.

```sh
git remote add upstream https://github.com/null2264/yokai.git   # once
git fetch upstream
git merge upstream/master
```

Jiangshi's own database migrations start at `31.sqm`, which creates `reading_sessions`. `32.sqm` creates the tables for linked series and changes waiting to sync. If Yōkai adds a migration with a number Jiangshi has used, move its change into a new one numbered after Jiangshi's last. Installs already past that number would never run it.

Yōkai's release and mirror workflows, Renovate config, funding links and issue templates are deleted on `main`. If a merge reports a modify/delete conflict on one of them, keep it deleted with `git rm <file>`. Yōkai's `master` still has those workflows, so don't push it to the fork, or disable them in the Actions tab first if you do.

## Reviewing Yōkai changes

The upstream repository is [null2264/yokai](https://github.com/null2264/yokai). Review its changes separately from Jiangshi's release history. With the upstream remote configured, run `git fetch upstream master` and `git log --oneline HEAD..upstream/master`. Check for equivalent local fixes before porting a change. Keep build-tool upgrades separate from behaviour changes.

Keep shipped migrations intact. Check the fresh schema and upgrade path separately. A backup import exercises different code from a database upgrade.

For changes to series navigation, open a populated series, restore it after process recreation and try a shortcut to a removed series. Include an empty chapter list and excluded scanlators. For Suwayomi, test duplicate chapter numbers on a disposable server and verify that a partial response leaves unmatched updates pending.

## Icon

Every icon is one shape in one colour, `ic_jiangshi_path` in `app/src/main/res/values/ic_jiangshi.xml`. The colours next to it make the variants, and debug and nightly builds override the default pair. `.github/assets/icon.svg` and `app/src/main/ic_launcher-playstore.png` are copies, so update them too if the shape changes.

## AI-assisted contributions

Jiangshi itself is developed with AI assistance (see the README), so AI-assisted pull requests are fine. Please test your change on a real device or emulator and say how you tested it.

## Licence

Contributions are made under the [Apache License 2.0](LICENSE), the same licence as the rest of the project.
