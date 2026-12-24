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

The page's address is the server's own, from `server.json`: https, compiled into the app. `Carrier` answers for it with
`WebViewAssetLoader`, so the page is same-origin with the server and its cookies are ordinary ones.

| Address | Answer |
|---|---|
| `/api/…` | The web view sends it to the server itself. The app is not given what a request carries, so it could not pass on a write |
| `/device/…` | 404: a phone has no engine |
| Everything else | A file of the interface; a page of the app's own (`/me`, `/s/…`) is `index.html`, by the same rule as Core's server |

**`server.json` names an address that does not exist** (`.test`) for now. The app does not talk to the official server
until sign-in is there.

## What is refused

- **An answer of `/api` as a page or in a frame,** however it was asked for: a link, a form, a frame, an object. 403.
- **Any other site in the page's place.** Links to them open in the browser; what gets past that is answered with 403.
- **What leaves the folder** of the interface, and any method but GET and HEAD for its files.
- **Redirects of what the page fetches cannot be refused by the app:** the web view follows them without asking. The
  page's policy does it (`connect-src 'self'`), and the app gives the page the same policy as Core's server.

Files and content addresses of the device, the location and unencrypted connections are switched off. A computer can look
into the page of a debug build only.
