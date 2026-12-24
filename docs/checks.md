# What was checked

[简体中文](checks.zh-CN.md)

On emulators with software drawing, with Core's sample data. Nothing was tried on a real phone. Back, a page that is busy, and
the rows that name `nav.back.gone` were tried with the Core commit in `core.json` and packages made with Gradle; the measures under
[With the finger](#with-the-finger) and the rest with the commits before it.

## The build

`./gradlew testDebugUnitTest lintDebug lintRelease assembleDebug bundleRelease`, with Gradle 9.9.4 and JDK 21 on Linux:

| What | Result |
|---|---|
| Unit tests | 134, all passed |
| Lint, debug and release | Nothing found. Set aside, each at its one place with the reason: views never made from a layout, calls whose feature was asked for before, a resource read by its name, scripts in the web view, back before Android 13, the long path of the drawn name. Three checks are off, which only say that something newer exists |
| Debug package | 9.0 MB (9,003,587 bytes), signed with the key Gradle makes for the computer |
| Release bundle (AAB) | 5.6 MB (5,592,086 bytes), unsigned; nothing of the test server is in it |
| The wrapper | Its SHA-256 and that of Gradle are the ones gradle.org publishes |
| Another sum in the list for `webkit-1.18.0.aar`; `junit` missing in the list; another sum for Gradle | The build stops each time, and names the file |

Packages made with Gradle were looked at again on Android 17 (WebView 149) and Android 11 (WebView 147 and 140): home and
a document, both light and dark, and the keyboard; on Android 17 also the icon, turned, unfolded, a low window, density,
text size and language, and later back, with the finger and without. The rest below was seen before that, with the code compiled without Gradle and without the small
changes lint asked for.

## On emulators

**Phone:** 411 × 914 dp. Android 17 (API 37.2) with WebView 149, unless another is named.

| What | Result |
|---|---|
| Home, dark, a document | The page fills the window. The page is told 24 px at the top and at the bottom; on home `insets.bottom` is 88 with the bar, 112 with the three-button bar |
| The bar: home and the notifications chosen, light, dark, with the three buttons, a low window, larger text, turned, unfolded, a dialog, the keyboard, a press, animations off (also on Android 11) | As described in [shell.md](shell.md#the-bar-at-the-bottom). Turned and unfolded there is none. In the back gesture the picture of the page before has the bar as it was, and nothing jumps when the page takes its place |
| Keyboard | The visual viewport goes from 914 to 578 px, the editing bar stands on the keyboard, `insets.bottom` is 0. Afterwards all is as before |
| The keyboard's motion, and the bar with it | [Below](#the-keyboards-motion) |
| Turned, unfolded (841 × 701 dp), a low window (411 × 381 dp), another density, larger text, another language, light and dark | The same page, activity and process each time. Text 1.5 times as large is so in the page too |
| A keyboard and a mouse plugged in and out (made up by the system's `uinput`) | The same page |
| Split screen, the settings below | The same page, 411 × 452 dp |
| Back from a document, from "Me", from search and from the sheet for a new page | One step each. While the keyboard is up, the first back only puts the keyboard away; the next closes the sheet |
| Back on home | The app goes to the background, and is on the same page when it is opened again |
| Started without a network | The interface opens and says that it cannot connect. The page knows it (`navigator.onLine`), and hears when the network goes and comes. Without the permission `ACCESS_NETWORK_STATE` it always reads as connected |
| The page's process ended | The page is there again at the same address |
| It ended three times, 12 s apart and more | The app says that the page could not be loaded; "Try again" opens the start page |
| A page that posts a form each time it opens | The app says that the page could not be loaded |
| Back while the page is busy for 0.9 s, once and twice | One step, two steps. On a machine under load the emulator sometimes makes no back of the second swipe; with a key it does |
| Back while the page is busy for 6 s | The app goes to the background, and the page has not gone back afterwards |
| The system's theme changed while the app was away | The new color from the first picture of the start on, both ways |
| `/api` as a frame, an object, a form | Not shown. A posted form leads to a refused page, and the app opens the page before again |
| Another site in the page's place, or in a new window | After a press it opens in the browser, the page stays. Without one, nothing opens |
| A link to a file of the interface | Nothing opens, the page stays |
| A link of ours to a new window | Opens in the page |
| Calls with a wrong payload, unknown calls | `denied`, `unsupported` |
| The page asks with `confirm`, `alert`, `prompt` or `beforeunload` (also on Android 11) | The web view's own dialog, in the system's language, light and dark. The answer reaches the page; back means no. The title of the first three names the page's address. The app's own dialogs are to take their place |
| A changed setting not saved yet, then back | The page's own dialog asks. Back closes it, back once more asks again, and only the answer leaves the page |
| The icon as a circle, as a rounded square, themed, themed and dark | As drawn |

### The keyboard's motion

The pinned Core (`5eed8d23`), on Android 17 with WebView 149 and Android 11 with WebView 147 and 140. In all of them
the top bar stood at the same place in every frame, and neither the web view nor the window scrolled or panned, with WebView
147 also with the cursor in a line that the keyboard covers. The one exception, on Android 11 after turning, is [repaired](#after-turning-on-android-11).

| What | Told |
|---|---|
| In and out | One message each, as the movement begins: 336 px on Android 17, 343 on Android 11, 327 with WebView 140, whose page ends above the system's bar; 285 ms, `[0.2, 0, 0, 1]` |
| Out while it still comes in | Both ends, the last one counts |
| Turned with the keyboard up | Duration 0. On Android 11 a passing height comes first (32 to 48, or 718 to 750 px); on Android 17 a 0, as the keyboard is back only after more than 100 ms here. Then the right height |
| Animations off | Duration 0 |
| A page that starts to listen, a page loaded again | What there is, duration 0; nothing without a keyboard |

The bar at the bottom, on home: the keyboard covers it as it comes and uncovers it as it goes. `insets.bottom` is 0 with the keyboard; afterwards it is 88 on Android 17, 80 on
Android 11, 64 with WebView 140, and with the three-button bar 112, 112 and 64. So it is after closing by back and by a tap
beside the field, on Android 17 also by the keyboard's own key; after a page opened with the keyboard up; turned; with a dialog
and its field; with the animations off; and when the field is pressed again 0 to 0.6 s after closing. A document has no bar.

At the normal speed, the frames in which neither the keyboard nor the bar covers the bar's place, by a log of each frame the
app draws; the page asked for the bar up to 0.3 s after the keyboard had gone:

| Closed on home | Closings | Frames with the place open | Without `BarWish` |
|---|---|---|---|
| Android 17, by back, the keyboard's key, a tap beside the field | 12 each | 0 of 2556 | Back and the key: 3 to 13 frames each, up to about a second. The tap: 0 |
| Android 11 with WebView 147, by back, a tap beside the field | 10 each | 0 of 1391 | Back: 1 frame in 3 of 4. The tap: 0 |

A film of Android 17 shows the same, looked through frame by frame at the normal speed and at a fifth of it. The bar stays away
when the keyboard of a dialog or a document goes. When a document is opened with the keyboard up, the page asks for the bar first
and takes it back 15 to 390 ms later, so that a part of it is seen for 2 to 9 frames, with `BarWish` and without.
WebView 140 was looked at only before `BarWish`.

With the animations five times slower, so that the emulator draws some frames of them, the first opening left out; Android 11
with WebView 147:

| Largest distance between the editing bar and the keyboard's edge | With the event | Without |
|---|---|---|
| Android 11, opening: a gap | 11 to 194 px, up to 4 frames | 34 to 297 px, up to 12 frames |
| Android 11, opening: the bar under the keyboard | 0 to 115 px, up to 1 frame | None |
| Android 11, closing: the bar under the keyboard | 93 to 294 px, up to 4 frames | 118 to 344 px, up to 5 frames |
| Android 11, closing: a gap | 0 to 55 px, up to 1 frame | None |
| Android 17, opening: a gap | 0 to 95 px, up to 30 frames | 179 to 307 px, up to 27 frames |
| Android 17, opening: the bar under the keyboard | 0 to 175 px, up to 20 frames | None |
| Android 17, closing: the bar under the keyboard | 0 to 108 px, up to 14 frames | 75 to 314 px, up to 26 frames |
| Android 17, closing: a gap | 0 to 93 px, up to 30 frames | 0 to 32 px, up to 1 frame |

The numbers say how late the emulator is, not how a phone looks: a message reaches the page 0.1 to 1.4 s after it is
sent, and the page draws one every 20 to 40 ms on average, on Android 11 often far fewer. **What is not better:** on closing
the editing bar now follows the keyboard a little late, where without the event it was under it; and at the normal speed on
Android 17 it is up to 248 px behind with the event and up to 253 without. Only two to eight frames see the keyboard move then,
and the message comes 90 to 180 ms late, of 285. Floating and split keyboards were not tried.

One thing is the same without the event. In films of a note on Android 17 at the normal speed, the page below the editing bar
is blank after closing until the page has drawn itself in the full height: 0.2 to 0.8 s in three films with the event, 0.6 and
0.7 s in two without.

### After turning, on Android 11

WebView 147, three-button bar. The keyboard is closed while the phone lies on its side, the phone is turned upright, home is
opened anew and the quick note pressed:

| | Openings | Said to be 798 of 914 px high at first | Page shifted by 343 px while the keyboard is up |
|---|---|---|---|
| Before the event `keyboard` | 10 | 10 | 1 |
| With it | 9 | 8 | 4 |
| Repaired | 5 | 0 | 0 |

In 3 more openings with the repair the app stayed open all the time: neither came. Opened anew without turning, neither came
in 10 openings before the event and 10 with it. With so few, one of ten and four of nine may be chance. The system says that height to
any app: it is in the window's insets, 2095 of 2400 of its pixels, until the keyboard stands.

### With the finger

Android 17, WebView 149, with injected touches.

| What | Result |
|---|---|
| Held at five places, from 15 to 90 % of the width | The page is 14 to 25 px behind the finger at each, of 1080 |
| Given up, from the left and from the right | The page is in its place, and `nav.back` was not sent |
| Let go: a list scrolled to 1414 px, a document to 349 px, and one to 182 px that scrolls in a box of its own | The same place as before. The document is the same to the pixel once the picture has gone; before that the picture is a little less sharp. No empty and no shifted frame |
| From `nav.back` to `arrived`, six times | 192 to 459 ms. The page can be used from then on |
| A picture | 7 to 130 ms to take, 2.5 MB. The memory of three is given back once the app is in the background |
| A menu | It goes with the finger, `move` comes every 300 ms at rest, and only the menu closes |
| Two swipes at once, a swipe and a key at once | One step for each; the second does not leave the app while the picture lies there |
| `nav.back.gone` | Once, after the picture has faded: 0.2 to 0.9 s after `arrived` here. Of two backs only after the last; with a small move for a page that may ask, too. Not after a gesture that was given up, and not for a menu. Home pressed under the picture: when the app is in front again |
| A page that never answers | The picture goes after 4 s. A second back after 3 s: 4 s after that one |
| A page that answers `asking`, or `stayed` | The page is back in its place, also when it goes back after all |
| A finger put down on the picture, that moves on once it is gone | The page scrolls on from where it is. Resting, it presses nothing |
| Turned, unfolded, a low window, light to dark, loaded again, the page's process ended, while held; the first four also while the picture waits | Nothing stays over the page. After the end of the process the picture goes when the system reports it: 5 s here |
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
| Back with WebView 147, earlier also 139: a page, a menu, a key, nothing before | One step each, at the same place. Nothing goes with the finger, as the system does not tell where it is |
| WebView 140 (140.0.7339.0): home, a document, both also dark, the keyboard | The app keeps the bars free: the page is 874 px high and is told 0 at the top, and of 64 px for the bar on home. The editing bar stands on the keyboard. Lists have their markers |
| WebView 139 (139.0.7258.0) | The page that asks for an update, light and dark |
| No WebView | The page that asks for an update, light and dark. With one installed meanwhile, the interface opens when the app comes to the front again |
| The page's process ended while the app was in the background (WebView 147) | None is started until the app comes to the front; then the page is there at the same address |

The WebViews there are Chromium's own builds from the point where a version was branched, not Google's.

**Not tried:** WebView 141 to 143, Android 12 to 16, a real fold with its hinge, a release build on a device, how smooth
or fast anything is on a phone, a screen reader. Two backs with a web that reads `nav.back.gone`: Core's `main` does not yet.

**Why not WebView 139:** the one tried here (139.0.7258.0) draws no list markers: no bullets, no numbers, no text given as
`list-style-type`, nor the triangle of `<details>`. It is so on a bare page too, and in Android's own app for testing
WebViews. 140.0.7339.0 and 147 draw them all. So the app asks for 140.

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
