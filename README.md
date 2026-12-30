<picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg"><img src="docs/images/logo-light.svg" height="48" alt="PetalBook"></picture>

# PetalBook for Android

[简体中文](README.zh-CN.md)

The PetalBook app for Android phones, tablets and foldables.

**Status: the web interface inside the app, with the bar at the bottom, the system's back, signing in with a password or
a code by email (over a provider once the server knows the app), and files: choosing, saving, sharing. The app does not talk to the official server yet, and there is nothing to install.**

## What this repository holds

A thin native shell around PetalBook's own web interface, which comes from
[PetalBook Core](https://github.com/PetalBook-Official/PetalBook-Core) and is packed into the app. Only data comes from
the server.

- **Native:** the bar at the bottom of a narrow window, back, the edges of the window, light and dark around the page,
  choosing, saving and sharing files.
  Later: passkeys, quick capture.
- **The engine:** Core's, as a library. It keeps chosen spaces on the device, to be read without a network. Only in the builds for testing so far.
- **Web:** everything else. A new feature is written once, for the web, and every platform has it.

The design is in Core's
[`docs/design/apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md): §7 is the
contract between an app and the web content. What was measured before this app was written is in
[`docs/design/android-web-view.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/android-web-view.md).

- [`docs/shell.md`](docs/shell.md): how the shell behaves
- [`docs/packaged-web.md`](docs/packaged-web.md): the interface in the package, and what the carrier lets through
- [`docs/engine.md`](docs/engine.md): the engine, how it is built and what the app does around it
- [`docs/test-build.md`](docs/test-build.md): the build for testers, and what Google Play needs for it
- [`docs/release.md`](docs/release.md): how a version goes out, to Google Play and to the website
- [`docs/updates.md`](docs/updates.md): how the app from the website updates itself, and how it differs from the one in Google Play
- [`docs/checks.md`](docs/checks.md): what was checked, on what, and how to do it again

## Needs

Android 11 or later, and Android System WebView 140 or later. With an older WebView the app asks to update it.

## Build

JDK 21, the Android SDK (platform 36), for the interface git, Go and Node.js in the versions Core asks for, and for the engine the NDK that `scripts/engine.sh` names.

```sh
scripts/web.sh                 # Core's interface, at the commit in core.json
scripts/engine.sh              # Core's engine, at the same commit
./gradlew testPlayDebugUnitTest lintPlayDebug assemblePlayDebug
```

Install the SDK's platform 36 and build tools 36.0.0 beforehand: the build fetches no part of the SDK. `./gradlew bundlePlayRelease`
makes the package for the store, unsigned. `assembleSiteDebug` makes a debug build of the one for the website.

## Licence

AGPL-3.0, like Core (see `LICENSE`). Contributions are on Core's terms; see [`CONTRIBUTING.md`](CONTRIBUTING.md). The
icons in the bar are Google's [Material Symbols](https://github.com/google/material-design-icons), under the Apache
License 2.0.
