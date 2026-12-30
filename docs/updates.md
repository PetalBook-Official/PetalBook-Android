# The app from the website updates itself

[简体中文](updates.zh-CN.md)

There are two builds of one app, with the same package name, version and signature, so that one can be installed over the other and nothing on the phone is lost.

| | `play` | `site` |
|---|---|---|
| Comes from | Google Play | PetalBook's website, as an APK |
| Updated by | Google Play | itself, as described here |
| `update.store` | The app's page in Google Play | The update, never a store |
| `update.state`, `update.check`, `update.download`, `update.restart`, event `update.changed` | Not there | There, where the build has an address |

Google Play allows no app from there to update itself, nor the permission to install packages for that purpose
([Device and Network Abuse](https://support.google.com/googleplay/android-developer/answer/16559646),
[REQUEST_INSTALL_PACKAGES](https://support.google.com/googleplay/android-developer/answer/12085295)). So the updater, its two permissions, its window
and its receiver are in `app/src/site` alone. Before each package is made, `CheckUpdater` in `app/build.gradle.kts` looks through its manifest and its libraries:
the build for Google Play stops if it has any of it, and the one for the website if it lacks some.

The rules are those of the desktop app
([its `docs/updates.md`](https://github.com/PetalBook-Official/PetalBook-Desktop/blob/main/docs/updates.md)): what is different here is what Android does differently.

## The address and the keys

`updates.json`, in the root of this repository, holds the address and the public keys; both are compiled in. While its address is `null` the app has no updater: the page is told of none, and nothing is
shown. **A release for the website is then refused** (`checkSite`), as a version that cannot update itself would stay behind for good.

- The address is https, without a slash at its end. No page and no server can name another.
- It holds two folders, `stable` and `beta`. The version decides which one an app reads: `1.2.0` the first, a candidate such as `1.2.0-rc.1` the second. A release is offered in `beta` too where it is higher than
  what is there, so that a tester comes to it from the last candidate. From then on that phone reads `stable`.
- Several keys may stand there, so that a new one can be brought in: first a version that knows both, then lists signed with both, and with the new one alone once the older versions are gone.
- **For a trial** `PETALBOOK_UPDATES='{"address":"https://localhost:8443","keys":["…"]}'`, or `petalbook.updates`, takes the file's place as the app is built. Only
  debug builds take it, and it may name this computer only. It has no folders.

## The list

`<address>/<channel>/updates.json`, 1 MiB at most:

```json
{ "signed": "<the list, as text>", "signatures": ["<Base64>"] }
```

A signature is Ed25519 over the bytes `petalbook-android-updates-v1\n` followed by the text of `signed`. The desktop's lists begin with other words, so neither app takes the other's. One signature by one
of the app's keys is enough; a list may have several. The text:

```json
{
  "v": 1,
  "channel": "stable",
  "serial": 12,
  "releases": [
    {
      "version": "1.1.0",
      "code": 14,
      "date": "2027-02-01",
      "packages": [{ "os": "android", "name": "PetalBook-1.1.0-android.apk", "size": 31457280, "sha512": "<hex>", "system": 30 }]
    }
  ]
}
```

- `channel` has to be the one that the app reads, and a list for `stable` holds no candidate: a list for testers cannot be passed off as the one for everybody.
- A package lies beside its list; a name holds letters, digits, `.`, `_` and `-` only.
- `serial` grows with every list, in each channel for itself. A smaller one than the app has seen there is refused, and so is one above a million, which would leave no room for the next. The app knows the number from its own state and from the last list, which it keeps.
- `code` is the `versionCode`, and it alone decides what is newer: Android goes by it too. `version` is what a person reads.
- `system` is the lowest API level it runs on. An older system is offered the newest release that suits it.
- `arch`, if it is there, is an ABI as Android names it, for a package that has the machine code of one only.
- One wrong field refuses the whole list. A release that is taken out is no longer offered, and is deleted where it was fetched already.

Someone who controls the address or the network can keep a new list back, which looks the same as being offline.

**Who checks the signature.** Android has Ed25519 from version 13 on, and the app begins at 11. Core's engine could do it, but a release does not have the engine yet, and it would be 26 MB for
one function. So it is Google's [Tink](https://github.com/tink-crypto/tink-java), which is maintained and has its own Ed25519 in Java. It is in the website's build alone. The other small library for it has had no version since 2018 and
takes signatures that were changed.

## What happens

1. 30 seconds after the start, and then every 4 hours while the app is in front, the list is fetched, one look at a time. After a failure it is tried again after 10 minutes, then at growing intervals up to 4 hours. **There is no
   service in the background:** an app that nobody opens does not look.
2. The package goes to `no_backup/updates`. One that broke off goes on where it stopped, also after the app was ended. Where the connection is metered, it is only said that
   there is a version, until the person asks for it; if it becomes metered on the way, the download stops there. There has to be room for the package twice, as Android makes a copy.
3. Size and SHA-512 are compared with the list. Then Android reads the package: it must be this app, with the `versionCode` of the list, a higher one than runs, and signed with the very certificate of
   the running app. What is not is deleted and not fetched again.
4. The app says that it is ready. **It never installs by itself.**
5. **Restart** (`update.restart`): a window of the app's own comes over the page (`UpdateActivity`).
   - Files that are still being saved are asked about first.
   - The first time, Android wants the person to allow that this app installs packages. The window says so and leads to that page of the settings. Android may end the app as it is allowed; the window comes back
     and goes on.
   - Back ends it for as long as the package is only being read. Once Android has it, Back does nothing until Android has installed it or asked: the app may be ended any moment, and nobody should be typing by then.
   - Android's question is kept if it comes while the app is not in front, and shown when the person comes back through the recent apps. The app's icon leads to the page instead: the installation ends, and the version stays ready.
   - The page is closed before Android is given anything, and only while another window lies over it. The web view writes what a page has stored up to a minute later, and at once when the page goes. Where the page was is noted.
   - The package is looked at once more, and its hash is taken again from the bytes that Android gets (`PackageInstaller`).
   - From Android 12 on nothing more is asked. Before, and wherever Android wants it, its own question comes.
6. Android ends the app and puts the new version in its place. The app then opens itself again, on the page where it was. Android 11 does not allow that: the person opens it, and is on that page too.

A person who says no is back on their page, and the version stays ready.

There is one package on the device at most. The version that runs deletes what it was installed from.

What is sent is a request for these files with `User-Agent: PetalBook/<version> (android; <abi>)`: no cookie, no identifier, nothing about accounts or pages. As with every request, the server sees the network address.
A redirect is not followed.

## When it goes wrong

- No network, a refused list, a full device, a package that differs: the running version goes on, and it is tried again later. `problem` in the state says which it was.
- An installation that Android refuses is said in the same window. After three times this package is left out; a full device does not count.
- **There is no way back to the version before.** Android installs no lower `versionCode` over a higher one, and removing the app takes away its data. A faulty version is repaired by a higher one. `returnedFrom` is always `null`.
- A phone that has the app from Google Play and then this package: Android decides whose updates it takes, and may ask before the other one is installed. The app says nothing of it.

## For the page

The state is the desktop's ([Core's `docs/design/apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md) §7.9), with `mode: 'self'`. `update.check` answers once it is known whether
there is a version. `update.restart` is `denied` when none is ready, or when the app is not in front.

The page says in `nav.bar` with `updateReady` that a version waits; the app then marks "Me" in [its bar](shell.md#the-bar-at-the-bottom) with a dot.

The bar of an app that is [too old for its server](shell.md#an-app-that-is-too-old) calls `update.check` in this build and opens "About", where the update is. `update.store` is still listed, for a page that asks for it: it looks, downloads whatever the connection costs, since it was asked for, and says in the app's own words what comes of it, with "Install" at the end. Where a version is ready it goes straight to the installation.

## Before a release

1. Decide the address and write it to `updates.json` of this repository. The server must serve the `updates.json` of each folder uncached, and should answer `Range`.
2. Make two keys, one for every day and a spare one that stays offline, never on a build server: `openssl genpkey -algorithm ed25519 -out updates-key.pem`. Without one of them no installed app can be updated again. It is not the desktop's.
   `node scripts/update-list.mjs key --key updates-key.pem` prints the public half; both go into `updates.json`.
3. The app's own signing key is the same for both builds: Google Play has to use the owner's ([test-build.md](test-build.md#google-plays-internal-testing)). **An APK that was signed otherwise can never be updated,** only removed, with what was not sent.
4. The rest happens by a tag: [release.md](release.md). `scripts/update-list.mjs` can also make and change a list by hand, for a trial.
5. Go through [the checks](checks.md#the-app-updates-itself).
