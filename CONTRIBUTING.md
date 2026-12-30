# Contributing

[简体中文](CONTRIBUTING.zh-CN.md)

The same rules as PetalBook Core apply here, including its contributor licence agreement (CLA): see Core's
[`CONTRIBUTING.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/CONTRIBUTING.md#contributor-licence-agreement).

Changes to the page editor or the rest of the web app go to Core; this repository holds the native app only.

## Working rules

- **Branches** start from the newest `origin/main`, one for each task. Nothing is pushed to `main` directly, and pushed
  history is not rewritten.
- **The app never changes Core's web on its way in:** no copy of it, and no styles or scripts put into the page.
  `bridge.js` offers the contract's object, reads the place in the history, drops a back that comes too late,
  and takes the presses on links to files to be saved and to other sites.
- **The contract has one home,** Core's `docs/design/apps.md` §7. A call or an event has the same name and does the same
  here and in PetalBook for iOS. What this app needs changed there is asked for in Core first.
- **What decides is apart from Android:** `Origin`, `Route`, `Call`, `Edges`, `Back`, `BackGesture`, `Start`, `Pictures`, `BarPlace`, `Palette`, `Look`, `Fade`, `Presence`, `Retry`, `RowChange`, `SigningOut`, `Elsewhere`, `FileName`, `Download`, `Picking`, `MenuChoice`, `MenuTurn`, `MenuPlace`, `FieldWait`, and in `site` `UpdateList`, `UpdateFetch`, `UpdateRecord`, `PackageSays` and `Updates` are plain Kotlin with
  unit tests. A change of behaviour starts with one of these tests.
- **This repository is public.** No private addresses, names of computers, e-mail addresses, local paths, certificates or
  keys, and none in screenshots. Test with Core's sample data, never with a real account.
- **What was not tried is "not tested"**, not "should work". A result names the device or the emulator, the version of
  Android and that of the WebView.
- **Nothing goes to Google Play,** and no signing or upload key is made, before the owner has agreed.
- **Documents** are in English (`X.md`) and in Chinese (`X.zh-CN.md`). Change both together.

## Gradle and libraries

They come from gradle.org, Google's Maven and Maven Central, and from nowhere else: `settings.gradle.kts` names no other
place, for plugins neither. Versions are fixed, and `gradle/verification-metadata.xml` holds the SHA-256 of what the build uses.
It stops at a file whose sum is another one or is not listed.

For another version of a library or of the Android plugin, change it where it is named, then

```sh
./gradlew --write-verification-metadata sha256 testPlayDebugUnitTest testSiteDebugUnitTest lintPlayDebug lintSiteDebug lintPlayRelease lintSiteRelease assembleDebug bundlePlayRelease
```

and read what changed in the list. `aapt2` is another file on macOS and Windows: add those two sums by hand. A sum that
changed while the version did not is a reason to stop.

For another Gradle, take the sum from [gradle.org](https://gradle.org/release-checksums/):

```sh
./gradlew wrapper --gradle-version <version> --gradle-distribution-sha256-sum <sum>
```

twice, since the first run still writes the old one's files, and compare `gradle/wrapper/gradle-wrapper.jar` with the sum for the wrapper on the same page. The workflow does so too.

What lint reports is repaired; a warning stops the build. Where it is wrong, the one place says so with the reason. Only the
three checks that report a newer version of something are off as a whole.

## A newer Core

Put the commit into `core.json`, run `scripts/web.sh`, and go through [`docs/checks.md`](docs/checks.md). The build
refuses an interface of another commit than the one named there.

Look at three things in Core at the same time: the policy its server gives the page (`client/webui/webui.go`), which
`Carrier.kt` repeats; where the router keeps the place of an entry (`history.state.idx`), which `bridge.js` reads;
and how a page slides (`web/src/components/ui/slide.ts`), which `BarSlide.kt` repeats.
