# The interface inside the app

[简体中文](packaged-web.zh-CN.md)

The app contains Core's complete web interface, and opens it without a network.

## Which one, and how it is built

`core.json` names one commit of Core. `scripts/web.sh` fetches exactly that commit into a folder of its own, builds it
with the versions in Core's lock file (`npm ci`), lets Core's own tool add the version of the interface and the entries of
the bar (`scripts/interface stamp`), and puts the result into `vendor/assets/web`, which git ignores.

The Gradle build stops when what is there is of another commit, or missing. So the interface in a package is always the one
that `core.json` names in the same commit of this repository.

## How it is served

The page's address is the server's own, [compiled into the app](#the-servers-address). `Carrier` answers for it, so the page is same-origin with the server and its cookies are ordinary ones.

| Address | Answer |
|---|---|
| `/api/…` | The web view sends it to the server itself. The app is not given what a request carries, so it could not pass on a write |
| `/api/app/…`, `/oauth/…` | 404: these are between the app and the server ([signing in](shell.md#signing-in)) |
| `/device/api/…` | [The engine](engine.md) of whoever is signed in, from what is kept on this device. 404 where there is none. Never as a page or in a frame, and only for a page of ours |
| `/device/…` | 404 |
| Everything else | A file of the interface; a page of the app's own (`/me`, `/s/…`) is `index.html`, by the same rule as Core's server |

Since the web view sends `/api` itself, uploads and answers that go on for long, such as events, need nothing from the app. The few requests of a sign-in [are sent by the app](shell.md#what-the-page-asks-the-server-meanwhile).

## The server's address

`server.json` names the official one, and nothing at run time can name another. **For now it is an address that does not exist** (`.test`).

A build for another server is given its address from outside, as the Gradle property `petalbook.origin` or in the environment:

```sh
PETALBOOK_ORIGIN=https://notes.example:8443 ./gradlew assemblePlayDebug
```

https, a host in small letters, and a port if it is not 443; anything else ends the build, which does not print what it was given. **Such an address
belongs in no file of this repository.** `shell.info` calls such a build `test`, and a debug build `development`; only one with the address of
`server.json` is a `release`. The build for testers is in [`test-build.md`](test-build.md).

Scheme, host and port are compared exactly, everywhere.

## What is refused

- **An answer of `/api` as a page or in a frame,** however it was asked for: a link, a form, a frame, an object. 403.
  A link to a file of a page is [saved](shell.md#saving-files) instead.
- **Any other site in the page's place.** Links to them open in the browser; what gets past that is answered with 403.
- **Our host at another port, or without encryption,** also for a picture: a cookie knows no port, so it would be sent along. 403.
  **Not when another site redirects a picture there:** the app does not hear of redirects, and the page's policy lets pictures come from any https
  address. As in a browser, whoever runs another port of the server's host has to be trusted.
- **What leaves the folder** of the interface, and any method but GET and HEAD for its files.
- **Redirects of what the page fetches cannot be refused by the app:** the web view follows them without asking. The
  page's policy does it (`connect-src 'self'`), and the app gives the page the same policy as Core's server.

Files and content addresses of the device, the location and unencrypted connections are switched off. A computer can look
into the page of a debug build only.
