# The engine: spaces kept on the device

[简体中文](engine.zh-CN.md)

Core's engine for a phone (`client/phone`) keeps chosen spaces on the device and brings them in step with the server, so that they can be
read and written without a network. The app has it as a library, opens it for whoever is signed in, and answers the page's `/device/api/…` from it. What
is said between the page and the app is Core's contract
([`apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md) §7,
[`server-spaces-offline.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/milestones/server-spaces-offline.md) §7, and
[`api.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/api.md), "Kept spaces on a phone").

**State: reading and writing, only in debug builds and the build for testers** (`KEEPS_SPACES` in `app/build.gradle.kts`, the one constant for all of it). A release has neither the
library nor the calls, and Core's interface shows nothing of kept spaces there.

| Where | What |
|---|---|
| `engine/bind` | A thin Go layer that gomobile can offer to Kotlin: strings, bytes and errors of one word |
| `engine/emulator` | What the library for x86_64 needs in addition |
| `scripts/engine.sh` | Builds it all into `vendor/engine`, which git ignores |
| `Engine`, `GoEngine` | What the app asks of an engine, and that by the library |
| `EngineKeeper` | Whose engine is open, and what the page gets of it |
| `LocalEngine`, `LocalKeeper` | [The pages of this device](#the-pages-of-this-device) |
| `Exports`, `SystemSaver` | What is unsent as files, and the system's window that saves them |
| `EngineRequest`, `NetworkWatch` | The engine's requests to the server, and what the network is |

## Building it

```sh
scripts/engine.sh [a clone of Core that has the commit]
```

Git, Go and the NDK that the script names, in `ANDROID_NDK_HOME` or `ANDROID_HOME`. Core is the commit in `core.json`, the same as the interface's, and the Gradle build
stops if what is there is of another one. After a change of `core.json`, `go mod tidy` in `engine/` where Core has other modules now.

The same sources give the same bytes, in whatever folder they are built: Go, the NDK and gomobile's binding are pinned, paths and build ids are left out. The script prints size and SHA-256.

| Core `71c8d8c6`, Go 1.27.5, NDK r28c | In the package | Compressed, about what a download grows by |
|---|---|---|
| `arm64-v8a` | 24.0 MB (24,007,712 bytes) | 9.3 MB |
| `x86_64`, for emulators, only in a debug build | 26.0 MB (26,036,992 bytes) | 10.1 MB |

- **Pages of 16 KB**, which newer devices have: the script looks at the libraries, and stops if they are not made for them.
- **`madvdontneed=1`** is built in. Without it Go on Android only marks memory that it does not need any more, and the system goes on counting it as the app's.
- **x86_64 has a changed copy of `modernc.org/libc`**, made while building: the module makes system calls there which Android ends an app for. arm64 has only the newer ones and is built from the module as it is.
- **32-bit devices** have no library. An app with this one is not offered to them.
- The licences of all that is in it are Core's list, in the package as `engine-licenses.txt`; the script stops if a module is missing in that list.

## Whose it is

One engine is open at a time, that of whoever is signed in to the app; its data are in `noBackupFilesDir/engine`, in a folder for each person. They are in no backup and go to no other device.

- **The page gets answers only from the engine of the person whose page it is.** While a sign-in is not finished, while it cannot be said who is there, during a sign-out, and with a session of the page's own, there is none: 404.
- **Another person signs in:** the copies of the one before are deleted, before the new engine opens. What of them is on no server stays, unseen, until its owner is back. That is what was not sent, a copy whose space the server does not have any more, which Core holds for 30 days, and files kept beside a copy.
- **Signing out** deletes the copies first, before the sign-in itself ends, with a network or without. What becomes of what is not sent is [below](#signing-out-with-something-unsent).
- **The app remembers who has a folder** until all of it is deleted, also where a file could not be deleted at the sign-out: each start, and each change of who is there, tries again.
- **Ended in the middle of a sign-out,** the app takes it up again at the next start, before a page of the account is open (`GoingOn`): a second window or a notice that is tapped waits too. Where the app starts in the place of this device, it is taken up as the account's place is opened. The engine is asked once more, without sending: with `discard` if the person had given up what is unsent, else without a choice. It goes on where nothing would be lost that they were not shown. Otherwise it is dropped: the person is still signed in, and all is there.
- **Nothing is concluded from not knowing:** a keystore that does not answer, a damaged file, or a person whom the server has not named yet deletes nothing.
- **The server ends a sign-in:** what it says of the copies (`copies`, `remove`) is kept with the end and passed on to the engine, which alone acts on it. A token that the server does not know says nothing, and nothing is deleted for it.

## The pages of this device

Core has a second engine, for pages that no account has (`client/phone/local.go`; `api.md`, "A phone without an account"). The app opens it in `filesDir/pages`, never inside the accounts' folder, and it stays open
until the app ends (`LocalKeeper`). It is given no server, token or person, and nothing that becomes of an account reaches it.

- **It is made by the person alone:** the first `places.open` makes the folder. Before that an account's page gets 404 from `/device/local/api`, and nothing is written. Whether there are such pages is read from the folder itself, so it is right after a restore too.
- **In its own place** the page asks `/device/api` and writes with `engine.request`, as an account's does of its own engine.
- **An account's page** reads the same pages below `/device/local/api`, to copy them, and writes one thing there: `PUT /device/local/api/handover/{account}`. The originals stay.
- **Left, the app pauses it,** in whichever place it is: what was typed goes to the pages' files, for the phone's backup. The same happens before an account's page reads.
- One that does not open is tried again the next time it is asked for, unless [a newer version of the app](#made-by-a-newer-version-of-the-app) made it.

## Made by a newer version of the app

An engine converts what an older version of the app has left as it opens. What a newer one has made it leaves as it is, and says `newer`: Core's `docs/design/apps.md`, "Files of another version of the app".
It tries nothing again, since another version of the app is another process, and deletes nothing, whatever was agreed to. "A newer version of the app saved what is on this device. Update the app to open it." is said over the page, with nothing but "Close", only where no page can say it (`Newer`, `Shell.sayNewer`).

- **Of the account:** once at each start. The page goes on with the server, without what is kept here.
- **Signing out** is refused with `newer`, for every `changes`, `everything: true` as well, and also where an account opens but one unsent change in it is of a newer version. The page then offers `changes: 'leave'`: the sign-in ends as always, the engine is closed and not asked, and its folder stays. Whoever signs in with that account after the update has it again. Until then nothing here remembers that it was to be deleted.
- **A sign-out that an earlier start had begun** and that gets `newer` now is not tried again: what was noted goes, and the folder stays.
- **Of the pages of this device:** `places.open` is refused with `newer`, and the page that asked says so. The app says it where nobody asked by the page: a notice that was tapped, and an app that starts there. That one goes to the account's place, which is the only one that can show something, and starts there from then on. After the update the pages are there when they are asked for. An account's page is told nothing by itself: it finds no pages of this device.
- **One page of a newer format** is read and never written. The app itself opens no page's file: all of it goes through the engine, which answers a write with 409. `engine/bind/format_test.go` asks for that with Core's own cases (`engine/page/testdata/formats.json`), once the Core of `core.json` has them.

## With the app's life and the network

- **Left, the app pauses the engine at once.** Android stops an app about 10 s later; a step that is being written goes on after that. Back in front, the server is asked. What is kept can be read in a pause too.
- **What the network costs is said first, then that it is back** (`NetworkWatch`), also when a network turns out to lead to the internet only later, as after a hotel's sign-in page. On one that costs, the engine lets the first copy of a space wait.
- **The app makes the engine's requests** with the system's own network code, so a proxy and the system's certificates count, and so do the rules in `network_security_config.xml`. No cookies, no redirects, nothing on the disk. An answer that breaks off is an error, never an end.
- **Tokens** come from the app's one sign-in, on the thread that asks the server for everything else of it, and go to the engine in memory only.

## What the page asks

| Listed where there is an engine | What it does |
|---|---|
| `copies.list` | `[{space, state, unsent}]` |
| `copies.set` `{space, keep, sure?}` | Answers when it is noted, not when the copy is there. `unsent` where a copy may be the last of a change, and `sure` was not said; `disk_full` where the device has no room for the copy |
| `copies.export` `{space}` | What of a space is unsent, saved as files. Nothing is deleted. `canceled` where the person closes the window |
| `engine.request` `{method, path, headers, body}` | A write below `/device/api/`, answered with `{status, headers, body}` as the engine gave them |
| `account.signOut.export` | Listed only: `account.signOut` takes `changes: 'export'` |
| `account.signOut.everything` | Listed only: `account.signOut` takes `everything: true` beside `changes: 'discard'` |
| `account.signOut.leave` | Listed only: `account.signOut` takes `changes: 'leave'` |
| event `copies.changed` `{space, state}` | One for each space of which anything changed; `removed` for one that is gone |
| `shell.info`, `engine` | The commit of Core that the engine is of |

`GET /device/api/…` is answered by `Carrier` as a stream. Never as a page or in a frame, and not where the request says that it comes from another site. Anything but `GET` and `HEAD` is refused there, 405: a write comes over the bridge. The web view skips to the beginning of a `Range` by itself, so `Engine.Part` says that this is done and gives the engine's part as it is. **Android ends an app that hands its web view an answer of 300 to 399**, so such a one becomes 502.

## Writing

- **Only the main frame of the app's own address** has the bridge's call, and only paths below `/device/api/` are taken, with a method that writes.
- **In pieces.** `bridge.js` makes bytes of the body and sends the call, and then the bytes in messages of 45,000. The app puts one body together at a time; the page sends the next one's pieces after it, without waiting for the answer. A long answer goes back in parts too.
- **Bounds:** 16 MiB for one body, 32 MiB for all that is on its way, 32 requests at once; beyond them `denied` or `failed`. Core's own limit for a page is lower, and its answer (413) comes through.
- **An answer means that it is on the disk.** If the app is ended before, the page has no answer, and the page of the space is the old one or the new one, whole.
- **The day** in a new page's name and in its `created` is the device's: the page sends how far it is from UTC (`tz`), and the engine counts with that. Go's own local time, which is UTC on Android, is used for none of it. The names of saved files are made in Kotlin, with the device's zone.

## Signing out with something unsent

| `changes` | What happens |
|---|---|
| none, or `send` | The engine sends what it can. If something is left, `unsent`, and all is as it was. Where nothing can be sent now, the engine says only that (`offline`, `paused`), so the app asks it again without sending |
| `export` | The files are saved first, then the copies are deleted. Closed without saving: `canceled`, and all is as it was. Nothing is written meanwhile |
| `discard` | What the person was shown is given up. If anything else is unsent, `unsent`: nothing is deleted, the engine stays open, the person stays signed in, and the page asks again with the list of now. The app does not try again by itself |
| `discard` with `everything: true` | From a person who was told that nothing can be shown. Also deletes an account whose database is damaged, but none [of a newer version of the app](#made-by-a-newer-version-of-the-app). For this one call: nothing on the disk says that it was asked for |
| `leave` | All of it stays on the device, for whoever signs in with the account again. The page offers it only after `newer` |

An engine that fails (`failed`, `disk_full`) refuses the sign-out with `failed`, or with `unsent` where something is known to be unsent or that cannot be found out. Only `discard` goes on then, and with any word but `unsent` and `newer` it lets the person out: the app closes the engine and tries once without it, and what cannot be deleted now is tried again at each start. All of these tries are `discard`, so none deletes what the person was not shown; what is left waits, unseen, until they sign in again. The same holds where the app cannot read who is signed in, as with a keystore that does not answer, and no engine is open: `unsent`, unless nobody has anything on this device. What `discard` leaves behind in that case stays, unseen, as it cannot be said whose it is.

- **One archive,** `<space> <day> <time>.zip`, in the system's own window for saving (`ACTION_CREATE_DOCUMENT`), with a folder for each space. Not a folder of the person's choice: Android lets nobody choose Downloads itself for that, and many cloud services do not offer it.
- **Looked at before anything is deleted:** the app reads the archive back and compares it with what it wrote. If that fails, or the system says that the document could not be written through to where it is kept, the document is deleted and the sign-out refused.
- **Android may take the app's window away** under the system's. The one made in its place gets the answer, and clears what the page has stored once the sign-out is done.
- **What the engine writes while it deletes,** because it came after the archive, stays in `noBackupFilesDir/engine-files/left`. The app offers it in a message, each time it comes to the front, until it is saved. Whoever uses the app then sees that message.

## The log

`adb logcat -s PetalBookEngine`. Core's warnings and errors, as its fixed sentences with ids and the kind of an error: no title, path, address or token (`engine/bind/log.go`).

## Tests

```sh
cd engine && GOWORK=off go test -race ./bind     # after scripts/engine.sh, which fetches Core
```

The app's side is in `EngineKeeperTest`, `LocalKeeperTest`, `CallTest`, `SigningOutTest` and `EngineRequestTest`, the page's in `tools/unit/writes.test.mjs`, and what was tried on an emulator in [`checks.md`](checks.md#the-engine).
