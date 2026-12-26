# The engine: spaces kept on the device

[简体中文](engine.zh-CN.md)

Core's engine for a phone (`client/phone`) keeps chosen spaces on the device and brings them in step with the server, so that they can be
read without a network. The app has it as a library, opens it for whoever is signed in, and answers the page's `/device/api/…` from it. What
is said between the page and the app is Core's contract
([`apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md) §7,
[`server-spaces-offline.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/milestones/server-spaces-offline.md) §7, and
[`api.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/api.md), "Kept spaces on a phone").

**State: reading only, and only in debug builds and the build for testers** (`KEEPS_SPACES` in `app/build.gradle.kts`). A release has neither the
library nor the calls. As nothing can be written, Core's interface takes the engine for none and shows no switch for keeping a space; the checks call it by its name.

| Where | What |
|---|---|
| `engine/bind` | A thin Go layer that gomobile can offer to Kotlin: strings, bytes and errors of one word |
| `engine/emulator` | What the library for x86_64 needs in addition |
| `scripts/engine.sh` | Builds it all into `vendor/engine`, which git ignores |
| `Engine`, `GoEngine` | What the app asks of an engine, and that by the library |
| `EngineKeeper` | Whose engine is open, and what the page gets of it |
| `EngineRequest`, `NetworkWatch` | The engine's requests to the server, and what the network is |

## Building it

```sh
scripts/engine.sh [a clone of Core that has the commit]
```

Git, Go and the NDK that the script names, in `ANDROID_NDK_HOME` or `ANDROID_HOME`. Core is the commit in `core.json`, the same as the interface's, and the Gradle build
stops if what is there is of another one. After a change of `core.json`, `go mod tidy` in `engine/` where Core has other modules now.

The same sources give the same bytes, in whatever folder they are built: Go, the NDK and gomobile's binding are pinned, paths and build ids are left out. The script prints size and SHA-256.

| Core `66072cdc`, Go 1.27.5, NDK r28c | In the package | Compressed, about what a download grows by |
|---|---|---|
| `arm64-v8a` | 24.0 MB (24,005,024 bytes) | 9.3 MB |
| `x86_64`, for emulators, only in a debug build | 26.0 MB (26,034,080 bytes) | 10.1 MB |

- **Pages of 16 KB**, which newer devices have: the script looks at the libraries, and stops if they are not made for them.
- **`madvdontneed=1`** is built in. Without it Go on Android only marks memory that it does not need any more, and the system goes on counting it as the app's.
- **x86_64 has a changed copy of `modernc.org/libc`**, made while building: the module makes system calls there which Android ends an app for. arm64 has only the newer ones and is built from the module as it is.
- **32-bit devices** have no library. An app with this one is not offered to them.
- The licences of all that is in it are Core's list, in the package as `engine-licenses.txt`; the script stops if a module is missing in that list.

## Whose it is

One engine is open at a time, that of whoever is signed in to the app; its data are in `noBackupFilesDir/engine`, in a folder for each person. They are in no backup and go to no other device.

- **The page gets answers only from the engine of the person whose page it is.** While a sign-in is not finished, while it cannot be said who is there, during a sign-out, and with a session of the page's own, there is none: 404.
- **Another person signs in:** the copies of the one before are deleted, before the new engine opens. What of them is on no server stays, unseen, until its owner is back. There is such a thing while nothing can be written too: a copy whose space the server does not have any more, which Core holds for 30 days, and files kept beside a copy.
- **Signing out** deletes the copies first, before the sign-in itself ends, with a network or without. If something would be lost it is refused with `unsent`, and all is as it was, unless the page has said `changes: 'discard'`. Where nothing can be sent now, the engine says only that (`offline`, `paused`), so the app asks it again without sending, and refuses for what is held too. An engine that is broken in any other way holds
  nobody: the sign-out goes on, and what is left is deleted later.
- **The app remembers who has a folder** until all of it is deleted, also where a file could not be deleted at the sign-out: each start, and each change of who is there, tries again.
- **Ended in the middle of a sign-out,** the app goes on with it at the next start, from the moment in which it was asked for: the engine may wait some seconds for a server that does not answer. A refusal takes that back. If the app was ended before the engine could refuse, the person is signed out, and what is on no server stays, unseen, unless they had given it up.
- **Nothing is concluded from not knowing:** a keystore that does not answer, a damaged file, or a person whom the server has not named yet deletes nothing.
- **The server ends a sign-in:** what it says of the copies (`copies`, `remove`) is kept with the end and passed on to the engine, which alone acts on it. A token that the server does not know says nothing, and nothing is deleted for it.

## With the app's life and the network

- **Left, the app pauses the engine at once.** Android stops an app about 10 s later; a step that is being written goes on after that. Back in front, the server is asked. What is kept can be read in a pause too.
- **What the network costs is said first, then that it is back** (`NetworkWatch`), also when a network turns out to lead to the internet only later, as after a hotel's sign-in page. On one that costs, the engine lets the first copy of a space wait.
- **The app makes the engine's requests** with the system's own network code, so a proxy and the system's certificates count, and so do the rules in `network_security_config.xml`. No cookies, no redirects, nothing on the disk. An answer that breaks off is an error, never an end.
- **Tokens** come from the app's one sign-in, on the thread that asks the server for everything else of it, and go to the engine in memory only.

## What the page asks

| Listed where there is an engine | What it does |
|---|---|
| `copies.list` | `[{space, state, unsent}]` |
| `copies.set` `{space, keep, sure?}` | Answers when it is noted, not when the copy is there. `unsent` where a copy may be the last of a change, and `sure` was not said |
| event `copies.changed` `{space, state}` | One for each space of which anything changed; `removed` for one that is gone |
| `shell.info`, `engine` | The commit of Core that the engine is of |

Not listed yet: `engine.request`, for writing, and the exports.

`GET /device/api/…` is answered by `Carrier` as a stream. Never as a page or in a frame, and not where the request says that it comes from another site. A write is refused by the engine itself, 403. The web view skips to the beginning of a `Range` by itself, so `Engine.Part` says that this is done and gives the engine's part as it is. **Android ends an app that hands its web view an answer of 300 to 399**, so such a one becomes 502.

## The log

`adb logcat -s PetalBookEngine`. Core's warnings and errors, as its fixed sentences with ids and the kind of an error: no title, path, address or token (`engine/bind/log.go`).

## Tests

```sh
cd engine && GOWORK=off go test -race ./bind     # after scripts/engine.sh, which fetches Core
```

The app's side is in `EngineKeeperTest` and `EngineRequestTest`, and what was tried on an emulator in [`checks.md`](checks.md#the-engine).
