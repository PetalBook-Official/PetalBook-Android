# The native shell

[简体中文](shell.zh-CN.md)

What the app does itself, around the interface that comes from Core. The contract between the two is §7 of Core's
[`docs/design/apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md). What was
checked is in [`checks.md`](checks.md).

## One page, one window

The window has one web view for as long as the app runs. Turning, splitting, folding, a keyboard or a mouse that comes or
goes, another text size or language, light and dark: none of them loads the page again. Android would make the activity
anew for each; the manifest names them all, and `Shell.configured` does what is left to do.

The page takes over the system's text size when it changes, without loading.

The page is opened again only when its process has ended, at the same address; in the background, only once the app comes
to the front. Lost twice within ten seconds or three times within ten minutes, it is not opened again by itself: the app
says so, and "Try again" opens the start page, as it may be that one page that cannot be kept open. The address that is
kept is always one that the interface draws, never a file or an answer of the server. A page that was refused, as after a
form posted to the server, gives way to the page before; four times within ten seconds, and the app says so too. When Android ends the app in the background, the history of the page comes
back with it.

## The bridge

`bridge.js` runs before any script of the page and offers `window.petalbookShell`. It speaks through the web view's own
message channel (`addWebMessageListener`), which is open to the app's one address only. `Bridge` checks address and main
frame again, and `Call` checks every payload before anything is done with it.

| Listed | What it does here |
|---|---|
| `shell.info` | `{app, bridge, os, channel}` |
| `link.openExternal` | http, https and mailto, in the browser or the mail app. Never the app's own address |
| `theme.set` | [Light and dark](#light-and-dark) |
| `app.ready` | Taken, and nothing done with it: there are no updates of the interface yet |
| `nav.bar`, event `nav.select` | [The bar](#the-bar-at-the-bottom) |
| event `insets` | [The edges](#the-edges-of-the-window) |
| `nav.back.state`, event `nav.back` | [Back](#back) |

`statusbar.share` is not listed: the page has the whole window from the start, and the web view tells it of the system's
bars. `keyboard.frame` is not needed: from WebView 139 on the page notices the keyboard by itself.

The app's own script uses the same channel for three things that are not in the contract: `document.starts`, so that a new
document begins without a bar and hears what covers it, `document.painted`, the color of the page's ground, and `back.went`,
that the page got the event `nav.back` in time.

## The bar at the bottom

As on iOS: the web decides whether it shows, which entry is on, how many are unread and what a press does. The app draws
it and reports every press, also of the entry that is on. It never selects one by itself. The five entries, their order,
names and icons come from Core's `navEntries.json` in the package; an app without that file has no bar and does not list
`nav.bar`, and the web then draws its own.

- It shows where the page is narrower than 768 dp, no keyboard is up, and the web asks for it.
- `room` in `nav.bar`: with `false` the page is told of the system's bar alone, with `true` the height of the bar counts
  also while a dialog hides it, so that the page behind holds still. Without it, the bar counts once it was shown.
- The names are in the system's language. The web's are in the account's; the two can differ.

## The edges of the window

The page fills the window to all four sides, behind the clock, the camera and the system's bar.

| WebView | Who keeps clear |
|---|---|
| 144 and later | The page: the web view tells it of the bars (`env(safe-area-inset-*)`) |
| 140 to 143 | The app: it keeps the bars free around the page, in the page's color, and takes them out of what the web view is told |
| Before 140 | Nobody: the app asks for an update of the WebView in place of the interface |

The system's insets go on to the web view unconsumed, the keyboard's too: the page then makes room for the keyboard by
itself. `insets` tells the page in CSS pixels what covers it; `bottom` counts the app's bar, and is 0 while the keyboard
is up. Less than 120 dp of keyboard is the strip of one on the desk, and the bar stands above it.

All of this is worked out in one place, `Edges.of`. The smallest width of a window is 320 dp. In a split screen
that gives it less, Android cuts it off.

## Light and dark

`theme.set` is kept, and from Android 12 on the system is told as well, so that the start screen has it too. What the app
draws, and the icons of the status bar, follow the color the page really has.

Behind the page is the page's own color: at a start before it is drawn, and at an edge being dragged. The last one is
kept for the next start. It belongs to a light or to a dark page, so it is not used once the page will be the other one,
as when the system changed its theme while the app was away. Without one it is Core's: `#ffffff` or `#0a0a0a`.

## Back

Only the page knows whether there is something to go back to. `WebView.canGoBack` leaves out steps that were made without
a touch, and `WebView.goBack` jumps over them, so neither is used.

- **The page tells the app** `nav.back.state` `{canGoBack}` at the start and on every change. While its last word was yes,
  the app answers back and sends the event `nav.back`. While it was no, the app has no part in back: the system shows where
  it leads, and leaves the app. A new document, or the end of the page's process, counts as no until it says otherwise.
- **Core does not send it yet.** Until it does, each back asks the page: is there a page before, or a layer open? Then
  `history.back()` in the page, else the app goes to the background. In that time the system cannot show beforehand that
  back leaves the app.
- From Android 13 on this is a callback that is registered only while back is the app's; before, the back key.
- **A page that is busy** has a second to go back, in both cases; after that the press is no longer its own, and half a
  second later the app goes to the background. A second press while the first waits is not passed on.
- With the keyboard up, the first back only puts the keyboard away. That is the system's.

**The coming form.** Core is going to send `nav.back.state` as `{does: 'none' | 'web' | 'shell', asks}` in place of
`{canGoBack}`, and only to an app that lists `nav.layers` as well. `does` says whether back closes something in the page,
leads to another page, or has nothing to do here. This app takes `{canGoBack}` and does not list `nav.layers`, so with such
a Core it goes on asking the page as it does now, until it takes the new form.

Back that follows the finger comes later. It belongs where the callback is made (`MainActivity.backChanged`), and
`nav.back` stays what is sent at its end.

## Other apps

A link to another site opens in the browser, and only after a press. The page itself can ask for it with
`link.openExternal`. A link to a file of the interface, or to what a phone does not have, leads nowhere.

## Before a release

- `data_extraction_rules.xml` needs a `<cross-platform-transfer>` (Android 16 QPR2, moving to an iPhone). While nothing is
  written there, everything may be taken along, the sign-in too. It asks for the identifiers of the iOS app.

## Not here yet

The official server, sign-in, passkeys, the share sheet, choosing files, downloads, notifications, updates of the
interface. A link to a file of the server does nothing for now.
