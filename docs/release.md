# Releases

[简体中文](release.zh-CN.md)

A release is made by a tag and sent out by a click. `v1.2.0-rc.1` is a candidate, for testers. `v1.2.0` is a release, for everybody.

**There can be candidates only, for now.** The build for testers keeps spaces on the device and the release does not yet, as it has no engine: a tester who got the release would no longer see them. The build refuses the tag of a release and says so, and nothing goes out. That ends by itself once the release has the engine (`KEEPS_SPACES`).

1. A tag `v*` on `main` starts [`build.yml`](../.github/workflows/build.yml): both packages, unsigned, in a **draft** release with their sums and a proof (attestation) that this run made them from this tag. It tests nothing again: it stops unless the same workflow passed on `main` for that commit.
2. The owner looks at the draft, and signs the package for the website if its key is not on GitHub (below).
3. Publishing the draft starts [`publish.yml`](../.github/workflows/publish.yml). It checks the proof first, then signs and sends exactly those files:

| | Candidate | Release |
|---|---|---|
| Server | `TEST_SERVER` of the environment | the one in `server.json`, no other |
| Build | `internal`: "PetalBook Test", with the engine, arm64 only | `release` |
| Google Play | internal testing | production, for 10 % of the phones; the rest by hand in the Play Console. The very first is for everybody, as Google spreads only updates. Also internal testing |
| Website | `<address>/beta` | `<address>/stable`, and `/beta` unless that is ahead |
| Then | | PetalBook-Site's workflow "Publish" with `mode=release` |

Google Play and the website are two jobs: what one of them lacks does not hold up the other. Without an address in `updates.json` a candidate goes to Google Play alone; a release is refused.

**A run can be repeated** (Actions, "Publish", "Run workflow", choose the tag): what is right already stays as it is. A published version is never built again: a change is a new version.

## Versions

The tag alone gives the version; nothing is edited in the repository. `versionCode` follows from it: `(major × 10000 + minor × 100 + patch) × 100 + candidate`, with 99 for the release itself. `1.2.0-rc.1` is 1020001, `1.2.0` is 1020099.
So both packages have the same, a repeated run has it again, and it rises in the order of the versions; a number counted from the runs would have none of these. The second and third number stay below 100, a candidate below 99.
Without a tag a build is what it was: `0.1.0`, code 2.

## Signing

[`scripts/sign-release.sh`](../scripts/sign-release.sh) signs in both places, on GitHub and on a computer. **First it asks GitHub whether our workflow made this package from this tag:** a draft's file could have been swapped by whoever can change releases. It needs `gh`, signed in, and the tag. `--built-here` leaves that out, for a package that was just built on the same computer, and never for one that was downloaded. Then it asks for the password, checks the result, and compares it file by file with the unsigned package. For the website it takes only the key whose certificate is in [`signing.json`](../signing.json).

- **Upload key** (Google Play): on GitHub.
- **App signing key** (website): the owner's choice.
  - *On GitHub*, as `APP_SIGNING_STORE`: everything happens by itself. Whoever gets at it can sign an app that phones take for PetalBook, and Android has no way to take the key back.
  - *On the owner's computer*: leave both secrets out. Before publishing the draft:

    ```sh
    git fetch --tags
    gh release download v1.2.0 --pattern '*-android-unsigned.apk'
    scripts/sign-release.sh site PetalBook-1.2.0-android-unsigned.apk <the app signing key, .p12>
    gh release upload v1.2.0 PetalBook-1.2.0-android.apk
    ```

    Without that the job "Website" stops and says so. Attach it then, and start "Publish" again.

## The very first upload

Google's interface for programs knows an app only once a package was uploaded by hand. Build it where the repository is:

```sh
scripts/web.sh && scripts/engine.sh
PETALBOOK_ORIGIN=https://… PETALBOOK_FIREBASE=/path/to/google-services.json scripts/release-packages.sh --play 0.1.0-rc.1 ~/first
scripts/sign-release.sh --built-here play ~/first/PetalBook-0.1.0-rc.1-play-unsigned.aab <the upload key, .p12>
```

The last line is the owner's: it asks for the password and makes `~/first/PetalBook-0.1.0-rc.1-play.aab`. Before the upload, in the Play Console, the app signing key has to be changed to the owner's own ("Change key"): afterwards that is no longer simple, and the package from the website and the one from Google Play could not replace each other.
Then "Internal testing", "Create new release", upload, send out. **The next version is `0.1.0-rc.2`,** by a tag. As long as Google calls the app a draft, which can last until its entry is complete, "Google Play" leaves each version in the console as a draft and says so: send it out there.

## Withdrawing

Actions, "Publish", "Run workflow", choose the tag, tick "Withdraw".

- Website: the version leaves the list of `stable` and `beta`, and the fixed link and `android.json` go back to the one before. The first version of a channel has none before it: publish a higher one.
- Google Play: a release that is still on its way to a part of the phones is halted. One that everybody has, or a candidate, can only be replaced by a higher version.
- Who has the version keeps it: Android installs no lower one. PetalBook-Site shows the version before after its next run.

## Changing the key of the list

Put the new public half into `updates.json` **beside** the old one and publish a release, signed with the old key. From the next one on `UPDATES_KEY` is the new key and `UPDATES_SECOND_KEY` the old one: the list has both signatures. Once hardly anyone has an app from before, take the old half and `UPDATES_SECOND_KEY` away.
A key that the version before does not know is refused. After a theft: `UPDATES_OLD_KEY` and, for one version, `UPDATES_NEW_KEY_FOR`; apps that know only the stolen key have to be installed anew.

## The environment `release`

| Name | | |
|---|---|---|
| `TEST_SERVER` | secret | the address for candidates, `https://…` |
| `FIREBASE_FILE` | secret | the text of `google-services.json`; without it no notices reach a closed app |
| `PLAY_SERVICE_ACCOUNT` | secret | the key file (JSON) of the service account |
| `PLAY_UPLOAD_STORE`, `PLAY_UPLOAD_STORE_PASSWORD` | secret | the upload key: `base64 -w0 upload.p12`, and its password |
| `APP_SIGNING_STORE`, `APP_SIGNING_STORE_PASSWORD` | secret | the app signing key in the same way, or neither |
| `UPDATES_KEY` | secret | the private key of the list, the whole PEM file. Not the desktop's |
| `UPLOAD_HOST`, `UPLOAD_PORT`, `UPLOAD_USER`, `UPLOAD_KEY`, `UPLOAD_HOST_KEY` | secret | as for PetalBook-Desktop |
| `TAILSCALE_CLIENT_ID`, `TAILSCALE_AUDIENCE`, `TAILSCALE_TAG` | secret | as there, with a federated identity for this repository |
| `SITE_APP_CLIENT_ID`, `SITE_APP_KEY` | secret | as there; without them the website is not renewed |
| `UPDATES_SECOND_KEY` | secret | only while a key is changed |
| `UPDATES_OLD_KEY`, `UPDATES_NEW_KEY_FOR` | variable | only after a theft |

What is missing is named when a job starts, before anything is sent. Gradle and its plugins see the first two only, and those end up in the packages: **whoever has a candidate's package can read the test server's address in it.** That is anybody who is signed in to GitHub, from the workflow's artifact, which is kept for one day, and everybody once the candidate is published. The log does not show it.

## Not tested

The workflows on GitHub, the real Google Play, the real server and private network, and the real keys. Tried on a computer: both kinds of packages, signing with throwaway keys, publishing over ssh to a local server with the desktop's rules, and Google Play against a stand-in.

## What the owner does, in this order

For the internal test at Google Play:

1. Play Console, "App signing", "Change key": hand over the app signing key, before the first package.
2. Build the first package with the address of the server for testers, and sign it with the upload key (above).
3. Upload it to "Internal testing", send it out, and give the testers the link.
4. Enter the certificate's fingerprint from `signing.json` in the test server's `assetlinks.json` and in Google's registration for signing in.

For the next ones by a tag:

5. GitHub: a ruleset for tags `v*` that lets only the owner create, change or delete them.
6. GitHub: the environment `release`, "Selected branches and tags", only the tag rule `v*`. Before the first tag.
7. Google Cloud: a service account with a key file, and the Google Play Android Developer API switched on.
8. Play Console, "Users and permissions": invite that account, for this app only, with the rights to release to testing and to production.
9. Enter `TEST_SERVER`, `FIREBASE_FILE`, `PLAY_SERVICE_ACCOUNT`, `PLAY_UPLOAD_STORE` and `PLAY_UPLOAD_STORE_PASSWORD`.
10. Tag `v0.1.0-rc.2` on `main`, look at the draft, publish it.

For the website:

11. Make two keys for the list, one for every day and a spare one that stays offline ([updates.md](updates.md#before-a-release)); enter the first as `UPDATES_KEY`.
12. Put both public halves and the address into `updates.json`.
13. Server: make `android/stable` and `android/beta`, and switch on the line `android/android-apk` in `nginx-http.conf` (PetalBook-Desktop, `deploy/updates`).
14. Tailscale: a federated identity for this repository's environment `release`.
15. Enter the `UPLOAD_*` and `TAILSCALE_*` secrets.
16. Decide where the app signing key stays; enter `APP_SIGNING_STORE` and its password, or sign by hand.
17. Allow the website's GitHub App here: `SITE_APP_CLIENT_ID`, `SITE_APP_KEY`.

For the first release:

18. Wait until the release has the engine, and put the official address into `server.json`.
19. Google Play: complete the entry, and for a personal account the closed test with 12 people for 14 days ([test-build.md](test-build.md#before-a-public-release)).
20. Tag `v1.0.0`, publish the draft, and raise the share in the Play Console afterwards.
