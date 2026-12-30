# The build for testers

[简体中文](test-build.zh-CN.md)

A release in everything but three things: the address of its server is given as it is built, it calls itself a test, and it is
signed with the debug key of the computer, so that it can be installed by hand. Nobody can look into it from a computer.

## Building it

```sh
scripts/web.sh
scripts/engine.sh
PETALBOOK_ORIGIN=https://notes.example:8443 ./gradlew assemblePlayInternal   # to install by hand
PETALBOOK_ORIGIN=https://notes.example:8443 ./gradlew bundlePlayInternal     # the form Google Play takes
```

The packages are `app/build/outputs/apk/play/internal/app-play-internal.apk` and `app/build/outputs/bundle/playInternal/app-play-internal.aab`.

- **Without an address the build stops** and says so. It never falls back to the one in `server.json`.
- **A release stops the other way round:** with another address than that of `server.json`, which may still be set on the computer.
- Instead of the environment, `petalbook.origin=…` can stand in `~/.gradle/gradle.properties`, outside the repository. **The address belongs in no
  file of this repository,** nor in a pull request. Whoever has the package can read it there.
- The server needs a certificate that Android itself trusts, for a name that is reachable for the testers. The app trusts no authority added by hand.

### Notices for a closed app

They go through Google's Firebase Cloud Messaging, and the app has to know the project's public ids. Google's own file has them, `google-services.json`: Firebase console, the project's settings, the Android app `app.petalbook.android`. It lies outside the
repository, and the build is told where:

```sh
PETALBOOK_FIREBASE=/path/to/google-services.json ./gradlew …   # or petalbook.firebase=… in ~/.gradle/gradle.properties
```

- Four values are taken: `mobilesdk_app_id`, `current_key`, `project_id` and `project_number`. They are public: whoever has the package can read them. **The key file of the service account is another file. It belongs on the server alone, and never in an app.**
- Without the file the app is built all the same, and says that notices are not possible for a closed app. With one that lacks this app the build stops.
- Testers' builds and releases talk to different servers, and each server sends through its own project: give each build the file of its server's.
- Google Analytics is not in the app, and need not be on in the project.
- For Google Play's Data safety form: the app then has "Device or other IDs", for its function, encrypted on the way, and only once notices are allowed.

| | Testers | Release |
|---|---|---|
| Name | PetalBook Test, in Chinese "PetalBook 测试版" | PetalBook |
| Icon | With a band "TEST" | Without |
| Version | `0.1.0-test` | `0.1.0` |
| `shell.info`, `channel` | `test` | `release` |
| Package name | `app.petalbook.android` | The same |

As the package name is the same, a phone holds one of the two. Android refuses to put one over the other if they are signed with different keys:
uninstall first, which also takes away what was not sent to the server. That also goes for a package installed by hand and one from Google Play.

## Google Play's internal testing

Uploading and signing are the owner's: [release.md](release.md) has the steps, and the build for it.

What Google asks for was read on its own pages on 2026-12-24. It changes often: read them again before starting.

### What the owner has to bring

| What | Details | Needed for internal testing |
|---|---|---|
| A [developer account](https://support.google.com/googleplay/android-developer/answer/6112435) | 18 or older, 25 US dollars once, a check of the identity. A personal account also has to show a real Android phone through the Play Console app. An [organization](https://support.google.com/googleplay/android-developer/answer/13634885) needs a D-U-N-S number, which is free | Yes |
| An [entry for the app](https://support.google.com/googleplay/android-developer/answer/9859152) | Name, package name, language, app and not game, free or paid, an address for contact by email, and the agreement to Google's rules, the export laws of the US and Play App Signing. **The package name can never be changed or used again** | Yes |
| [Signing by Google](https://support.google.com/googleplay/android-developer/answer/9842756) | Google keeps the key that phones see. It must be the owner's own, handed over with "Change key" before the first package, as the package for the website is signed with it too. Beside it the owner has an upload key (RSA, 2048 bits or more) and keeps it outside the repository. Google can replace a lost upload key | Yes |
| The [testers' addresses](https://support.google.com/googleplay/android-developer/answer/9845334) | A list of the email addresses of their Google accounts, 100 at most. They get a link from the owner; the app is not found by searching | Yes |
| A [privacy policy](https://support.google.com/googleplay/android-developer/answer/9859455) | A public address, in the store's entry and in the app | The pages do not say that internal testing is exempt. Best to have it |
| [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469) | What the app collects and why, whether it is encrypted on the way, how to have it deleted | No, for an app that is in internal testing alone. For every other track, yes |
| [Deleting an account](https://support.google.com/googleplay/android-developer/answer/13327111) | A way in the app, and a public page for those who no longer have the app | With data safety |
| The rest of ["App content"](https://support.google.com/googleplay/android-developer/answer/9859455) | Advertising, the age it is for, the questions for the age rating, and an account for Google's reviewers, as the app needs a sign-in | An internal test can start before the entry is complete |

### Uploading

The package of a candidate, and not what `bundlePlayInternal` makes: Google Play does [not take](https://developer.android.com/studio/publish/app-signing) what is signed with a debug key, and takes each `versionCode` once.
How it is built, signed and uploaded, the first by hand and the next by a tag, is in [release.md](release.md). It is there within minutes; for the first upload a made-up name may show for up to 48 hours.

`targetSdk` 36 is what Google [asks for](https://support.google.com/googleplay/android-developer/answer/11926878) of new apps since 2026-08-31.

### Before a public release

For a **personal account made after 2023-11-13** Google asks for a [closed test](https://support.google.com/googleplay/android-developer/answer/14151465)
first: at least 12 testers who stay in it for 14 days in a row. Who leaves and comes back starts again. **Internal testing does not count.** After that the
owner applies for access to the public track; the answer usually takes seven days or less. An organization's account is not named there.
