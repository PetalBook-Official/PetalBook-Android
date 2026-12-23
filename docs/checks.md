# What was checked

[简体中文](checks.zh-CN.md)

On emulators with software drawing, with Core's sample data and the Core commit in `core.json`. Nothing was tried on a
real phone, and no time was measured.

**Phone:** 411 × 914 dp. Android 17 (API 37.2) with WebView 149, unless another is named.

| What | Result |
|---|---|
| Home, dark, a document | The page fills the window. The page is told 24 px at the top and at the bottom; on home `insets.bottom` is 80 with the bar |
| Keyboard | The visual viewport goes from 914 to 578 px, the editing bar stands on the keyboard, `insets.bottom` is 0. Afterwards all is as before |
| Turned, unfolded (841 × 701 dp), a low window (411 × 381 dp), another density, larger text, another language, light and dark | The same page, activity and process each time |
| A keyboard and a mouse plugged in and out (made up by the system's `uinput`) | The same page |
| Split screen, the settings below | The same page, 411 × 452 dp |
| Back from a document, from "Me", from search and from the sheet for a new page | One step each. While the keyboard is up, the first back only puts the keyboard away; the next closes the sheet |
| Back on home | The app goes to the background |
| `nav.back.state`, said by the check in the page's place | After yes, the event `nav.back` comes once. After no, the system leaves the app |
| Started without a network | The interface opens and says that it cannot connect |
| The page's process ended | The page is there again at the same address |
| The system's theme changed while the app was away | The new color from the first picture of the start on, both ways |
| `/api` as a frame, an object, a form | Not shown. A posted form leads to a refused page, and the app opens its own again |
| Another site in the page's place | Opens in the browser, the page stays |
| Calls with a wrong payload, unknown calls | `denied`, `unsupported` |
| The icon as a circle, themed, themed and dark | As drawn |

**Known:** when the window's width or the density changes, the place in the text moves a little. That is Core's, and is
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

`first.mjs` signs in, and the others go on from there: `changes.mjs`, `plugged.mjs`, `back.mjs`, `starts.mjs`, `safe.mjs`,
and `split.sh`. They need Node.js, `adb` and one device; `DEVTOOLS_PORT` and `SERVER_PORT` name other ports. They write
what they found to `results.jsonl`, beside the pictures. `scripts/dev-server.sh off` ends the debug builds' talk to this
computer.
