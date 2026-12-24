# What was checked

[简体中文](checks.zh-CN.md)

On emulators with software drawing, with Core's sample data and the Core commit in `core.json`; what is under
[With the finger](#with-the-finger) with Core's `1356cf2b` and `ab58aef0`, which are not in its `main` yet. Nothing was tried on a real phone.

**Phone:** 411 × 914 dp. Android 17 (API 37.2) with WebView 149, unless another is named.

| What | Result |
|---|---|
| Home, dark, a document | The page fills the window. The page is told 24 px at the top and at the bottom; on home `insets.bottom` is 80 with the bar |
| Keyboard | The visual viewport goes from 914 to 578 px, the editing bar stands on the keyboard, `insets.bottom` is 0. Afterwards all is as before |
| Turned, unfolded (841 × 701 dp), a low window (411 × 381 dp), another density, larger text, another language, light and dark | The same page, activity and process each time. Text 1.5 times as large is so in the page too |
| A keyboard and a mouse plugged in and out (made up by the system's `uinput`) | The same page |
| Split screen, the settings below | The same page, 411 × 452 dp |
| Back from a document, from "Me", from search and from the sheet for a new page | One step each. While the keyboard is up, the first back only puts the keyboard away; the next closes the sheet |
| Back on home | The app goes to the background, and is on the same page when it is opened again |
| Started without a network | The interface opens and says that it cannot connect. The page knows it (`navigator.onLine`), and hears when the network goes and comes. Without the permission `ACCESS_NETWORK_STATE` it always reads as connected |
| The page's process ended | The page is there again at the same address |
| It ended three times, 12 s apart and more | The app says that the page could not be loaded; "Try again" opens the start page |
| A page that posts a form each time it opens | The app says that the page could not be loaded |
| Back while the page is busy for 0.9 s, once and twice | One step |
| Back while the page is busy for 6 s | The app goes to the background, and the page has not gone back afterwards |
| The system's theme changed while the app was away | The new color from the first picture of the start on, both ways |
| `/api` as a frame, an object, a form | Not shown. A posted form leads to a refused page, and the app opens the page before again |
| Another site in the page's place, or in a new window | After a press it opens in the browser, the page stays. Without one, nothing opens |
| A link to a file of the interface | Nothing opens, the page stays |
| A link of ours to a new window | Opens in the page |
| Calls with a wrong payload, unknown calls | `denied`, `unsupported` |
| The icon as a circle, as a rounded square, themed, themed and dark | As drawn |

### With the finger

Android 17, WebView 149, with injected touches.

| What | Result |
|---|---|
| Held at five places, from 15 to 90 % of the width | The page is 14 to 25 px behind the finger at each, of 1080 |
| Given up, from the left and from the right | The page is in its place, and `nav.back` was not sent |
| Let go: a list scrolled to 1414 px, a document to 349 px | The same place as before. The document is the same to the pixel once the picture has gone; before that the picture is a little less sharp. No empty and no shifted frame |
| From `nav.back` to `arrived`, six times | 192 to 459 ms. The page can be used from then on |
| A picture | 7 to 130 ms to take, 2.5 MB. The memory of three is given back once the app is in the background |
| A menu | It goes with the finger, `move` comes every 300 ms at rest, and only the menu closes |
| Two swipes at once | One step for each; the second does not leave the app while the picture lies there |
| A page that never answers | The picture goes after 4 s |
| A page that answers `asking` | The page is back in its place |
| A finger put down on the picture, that moves on once it is gone | The page scrolls on from where it is. Resting, it presses nothing |
| Turned, unfolded, a low window, light to dark, loaded again, the page's process ended, while held; the first four also while the picture waits | Nothing stays over the page |
| 841 dp wide | Nothing goes sideways, the page fades |
| Animations off, the three-button bar, a key | Nothing is drawn, `nav.back` has no `began` |
| The keyboard is up | The first back only puts it away |
| A page that shows a new token | The plain ground in the gesture, an empty card among the recent apps after going home, and a screenshot shows the page |

How smooth it is cannot be told here: plain scrolling takes longer for a frame on this emulator than the gesture.

**Tablet:** 1280 × 800 dp, Android 17, WebView 149. Home and a document have the web's sidebar and no bar at the bottom.
With the keyboard up the editing bar stays at the top, and the visual viewport is 424 px high.

**Android 11,** 411 × 914 dp:

| What | Result |
|---|---|
| WebView 147: home, dark, a document, the keyboard, split screen, everything of the table above under back, changes, starts, `/api` and new windows | As on Android 17. A language for one app alone does not exist there, so changing it was not tried |
| WebView 139: home, dark, a document, the keyboard | The app keeps the bars free: the page is 874 px high and is told 0 at the top, and of 56 px for the bar on home. The editing bar stands on the keyboard |
| Back with WebView 139 and 147: a page, a menu, a key, nothing before | One step each, at the same place. Nothing goes with the finger, as the system does not tell where it is |
| No WebView | The page that asks for an update, light and dark. With one installed meanwhile, the interface opens when the app comes to the front again |
| The page's process ended while the app was in the background (WebView 147) | None is started until the app comes to the front; then the page is there at the same address |

The WebViews there are Chromium's own builds from the point where a version was branched, not Google's.

**Not tried:** a WebView that is there but older than 139 (the comparison has unit tests), 140 beyond one document, 141 to 143, Android 12 to 16, a
real fold with its hinge, a release build, how smooth or how fast anything is on a phone, a screen reader.

**Known, to be looked at on a real phone:** the WebView 139 tried here (139.0.7258.0) draws no list markers: no bullets, no
numbers, no text given as `list-style-type`, inside or outside, nor the triangle of `<details>`. It is so on a bare page
too, and in Android's own app for testing WebViews, so it is neither this app nor Core. It stays so after scrolling and
loading again. 140.0.7339.0 and 147 draw them all, and so does Chromium 139 on a desktop. What a page writes itself
(`::before`, `::marker` with `content`) is drawn. Nothing is changed for it.

**Known in Core:** when the window's width or the density changes, the place in the text moves a little. That is Core's, and is
being repaired there.

## Again

```sh
tools/dev-server/certs.sh                    # an authority for this computer alone
npm run dev:mock:accounts -- --port 21510    # in Core's web folder: the sample data
node tools/dev-server/server.mjs 21500 21510
scripts/dev-server.sh 21500 tools/dev-server/certs/authority.crt   # then build and install a debug build
adb reverse tcp:21500 tcp:21500
OUT=<a folder outside the repository> node tools/checks/first.mjs phone
```

`first.mjs` signs in, and the others go on from there: `changes.mjs`, `plugged.mjs`, `back.mjs`, `finger.mjs`, `held.mjs`, `starts.mjs`, `lost.mjs`,
`slow.mjs`, `refused.mjs`, `safe.mjs`, `windows.mjs` and `split.sh`. They need Node.js, `adb` and one device; `DEVTOOLS_PORT` and `SERVER_PORT` name other ports. They write
what they found to `results.jsonl`, beside the pictures. `scripts/dev-server.sh off` ends the debug builds' talk to this
computer.
