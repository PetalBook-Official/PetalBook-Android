# The native shell

[简体中文](shell.zh-CN.md)

What the app does itself, around the interface that comes from Core. The contract between the two is §7 of Core's
[`docs/design/apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md). What was
checked is in [`checks.md`](checks.md).

## One page, one window

The window has one web view for as long as it shows [one place](#two-places). Turning, splitting, folding, a keyboard or a mouse that comes or
goes, another text size or language, light and dark: none of them loads the page again. Android would make the activity
anew for each; the manifest names them all, and `Shell.configured` does what is left to do.

The page takes over the system's text size when it changes, without loading.

The page is opened again only when its process has ended, at the same address; in the background, only once the app comes
to the front. Lost twice within ten seconds or three times within ten minutes, it is not opened again by itself: the app
says so, and "Try again" opens the start page, as it may be that one page that cannot be kept open. The address that is
kept is always one that the interface draws, never a file or an answer of the server. A page that was refused, as after a
form posted to the server, gives way to the page before; four times within ten seconds, and the app says so too. What says so fades in, in 150 ms. "Try again" takes no second
press, shows after 300 ms that it is under way, and the notice stays until the page has a picture, or another one takes its
place. When Android ends the app in the background, the history of the page comes
back with it.

## The start

From the press on the icon to the first screen the app shows PetalBook's mark on the brand's magenta, never an empty page: Core's
`docs/design/apps.md` §7.10. `Start` knows how long, without a view, and its tests; `StartScreen` draws it, over the page and the bar.

| What is there | Who draws it |
|---|---|
| The ground alone, `#be185d` in light and dark | The system, while the app is not there yet: from Android 12 on its start screen, whose icon is an empty picture (without one it would take the app's); on Android 11 the window's background |
| The bud grows, the leaves unfold: 0.73 s | `start_motion.xml`. The system moves it apart from the app's main thread, which makes the web view and loads the page meanwhile |
| The mark stands | The same picture, as it has come to rest |
| It fades with its ground and grows to 1.12, in 250 ms | `StartScreen`, over the page |

- **It leaves** once its motion has ended and the page has said `app.shown`, and the web view has that on the screen
  (`postVisualStateCallback`, then a picture that did not take long, or the fourth: a page's first ones can take longer than the whole fade). Also after ten seconds, and where the app itself has something to say in the
  page's place: that the page could not be loaded, or that the WebView is too old. Those two are under it, and it gives way to them.
- **If the page's process ends meanwhile,** the app loads the page again, and the mark stays until the new one says `app.shown`; the ten seconds
  are still those from the start.
- **The system's start screen is taken away at once** (`setOnExitAnimationListener`). By itself it would go with a motion of its own that
  shifts the window under it. The mark sets out only then. Where none has come 300 ms
  after the window's first picture, it sets out without, and once more from the beginning should one still have lain over it.
  Android 11 always goes that way: it fades its screen out after that first picture, and tells the app nothing.
  `StartScreen` asks for the picture itself, as nobody else may; and 1.5 s after the window's first layout the mark sets out whatever is missing.
- **The web view is made after the motion's first picture,** as making it holds the main thread. On Android 11 it is made while
  the system's screen fades, before the motion: the page does not wait for it. What Android tells the window before that waits
  for the shell (`MainActivity.early`).
- **When:** each time the app has to load its page into a new window: at a cold start, also where Android had ended the app in the
  background. Not on coming back to a window that is there, on turning, folding or another theme, nor where the page is loaded again. If the
  system makes the window anew in the middle of it, the mark stands there at rest.
- **With the system's animations off** the whole mark is there from the first picture on, and only fades.
- A touch does not reach the page, also not a finger that stays down after the mark has gone. Back leaves the app. A screen reader does not find
  the mark. Dialogs, the app's, the page's and the system's, are over it.
- The icons of the system's bars are light on it, and follow the page's ground from the moment it leaves.

## Two places

Beside the account's pages there can be pages of this device, which no account has: Core's `docs/design/apps.md` §6.8. Each is a place (`Place`), and the window
shows one at a time, with a `Shell` and a web view of its own. `places.list` and `places.open` are listed only where the build has [the engine](engine.md#the-pages-of-this-device)
and the web view can keep two storages apart (`Places.areThere`); without them there is no second place, and the page shows no way to one.

- **Each place has a storage of its own:** the account's is the web view's default one, as before, and the other's the profile `local` (`MULTI_PROFILE`). A sign-out clears the default one as a whole
  and does not know the other. Chromium's source has the feature from the lowest WebView that the app takes, 140, on.
- **In the pages of this device** nothing is asked of a server: `/api` is answered with 404 by the app itself. No call of an account, a sign-in or a copy is listed there, and one that is made all the same is `unsupported`.
- **The account goes on.** Whoever is signed in stays so, and their engine sends what waits, with the app in front (`SignIn.Behind`). What a sign-out that was cut off has still to clear in the web view waits until the account's place is opened.
- **From one to the other** (`MainActivity.goTo`): the window as it is on the screen stays over everything (`PlaceCover`) while the other page opens under it, and fades in 200 ms once that has said `app.shown`, or after ten seconds.
  If the pages of this device do not open, the call says `failed`, or `newer` where [a newer version of the app](engine.md#made-by-a-newer-version-of-the-app) made them, and the page stays.
- **Where each one was** is kept with the window, as Android keeps it: a place that is opened again is where it was, with its history. The app starts in the one that was shown last, but in the account's if [a newer version of the app](engine.md#made-by-a-newer-version-of-the-app) made the pages of this device.
- Light, dark and the palette are each place's own, and so is the list of [downloads](#saving-files): what was saved from the pages of this device stays there after a sign-out, and no account sees it.
- Back does in both what [it does](#back). It does not lead from one to the other.

**In the phone's own backup** are the pages of this device and nothing else (`data_extraction_rules.xml`, `backup_rules.xml` for Android 11): not the sign-in, an account's copies, the web view's storage or the app's settings. Android's cloud gets them only encrypted by
the phone, and without `state`, which is made again, and `kept`, the older versions: it takes 25 MB of an app and nothing of one that has more. A move to a new phone takes `kept` too. The app promises
none of it. After a restore, a page is as old as it was (`PagesBackup`): Android itself would set January 1970.

## Reminders

The page hands over the whole list of its place (`reminders.set`, Core's `docs/design/apps.md` §7.2), and the app shows the notices, also when it does not run: `Reminders` has the rules, `SystemNotices` Android's part,
`ReminderReceiver` hears the alarm. The calls are listed in both places, and only where there are [two](#two-places). A release has none of it, nor the permission for the alarm: that is in `src/keeps/AndroidManifest.xml`.

- **The lists** are in `no_backup/reminders`, a file for each place, and one with what was said (`said`). A sign-out deletes the account's list, and nothing of an account touches the other.
- **One alarm** stands for the next one of both places. What is due when it comes is shown, and the next is set. The same title at the same minute in both places is one notice. None comes twice, also after the clock was set back.
- **At the minute** only where the person has allowed "Alarms & reminders" (`SCHEDULE_EXACT_ALARM`; Android 11 asks for nothing). Without it there are two alarms, a window of ten minutes and one that also comes while the phone sleeps, up to about an hour late. The
  second stands beside an exact one too: Android ends the app and drops exact alarms, without a word, when the permission is taken back.
- **Set anew** after a start of the phone, an update of the app, a change of the clock, the time zone or the language, when alarms are allowed, and each time the app comes to the front. That last one is all there is after a "Force stop", which takes every alarm away. What was missed meanwhile comes then.
- **Not shown:** what was due while notices were off, and a time that had passed by more than a minute when it was first in the list.
- **The system's question** comes with `ask` or [after the first sign-in](#notices-of-the-account), whichever is first, and only once. One that was wiped away is not answered (`unasked`), and neither brings it again.
- **The notice** has the to-do's title and the name of its space. A locked screen that hides what is private says "To-do reminder" alone ([more](#what-a-locked-screen-shows)). The channel, "Reminders", has the app's language, and a new name when that changes.
- **A tap** opens the to-do's place at its page: by `nav.open` where the page is up and has said `app.shown`, else by loading it. The notice names the to-do by its key alone, and the app looks up the address in its list, so that another app that starts the window leads nowhere.

- **With the server's notices** no to-do comes twice: what the phone [leaves to the server](#who-reminds) it does not say itself.

## Notices of the account

What the server has Google bring to a closed app: Core's `docs/api.md`, "Push", and `docs/design/apps.md` §7.2. `Pushing` has the rules, `PushKeys` opens what is sealed, `Pushed` reads a message, `SystemPush` is Android's and Google's part, and
`PushService` gets the messages. Everything is listed in the account's place alone, in a release too.

- **Where it is possible:** the build has the public ids of a Firebase project ([the build for testers](test-build.md#notices-for-a-closed-app)), the phone has Google's services, and the server has a key for them. Else `push.state` says
  `unavailable`: nothing is asked, no error is shown, and reminders go on.
- **Google hears nothing** before notices are allowed and somebody is signed in. The library does not start with the app, and what measures or reports is left out of it (`build.gradle.kts`, `AndroidManifest.xml`). What Google sees of a message is in Core's `docs/api.md`.
- **One question** for reminders and these. From Android 13 on the app puts it once on a device, by itself, after the first sign-in: when the page of somebody signed in says what is unread (`notices.keep`), and nothing lies over it, neither the start nor a dialog of the page, the app or the system (`FirstAsk`). That it was put is kept through a sign-out and an update, so a second person is not asked. `reminders.set` with `ask` puts it where it was never put, also without an account. Wiped away or refused, it comes again only by a press, `push.enable`, or is changed on the system's page. Whichever it was, both follow. Before Android 13 there is no question, and notices are on.
- **The address and the keys** are of one sign-in. They are made at its first use, and the server is told at each start of the app, and when the address, the keys, `asOf` or `until` changed. Without an answer it is tried again when a network is there, and while the app is in front. Google's library says the address by itself each time it is asked, so that the app asks only for the first one, when another one is said, and after a day; never twice within a minute. Turned
  off in the system, the server is told once. The private key lies in `no_backup/push`, under a key of the Android Keystore: before Android 12 that cannot hold a key for this itself.
- **A sign-out** destroys the keys and takes the notices away at once, also without a network. What still comes to the old address is dropped, and nobody gets a new one before Google has given the old one up. The same goes for somebody else, or the same person, who signs in anew.
- **A message** is data alone, and the app draws the notice: who and what, where that opens with the keys and is of this notice; the sentence of the group, whatever else is the case. With the account's page in front there is no notice, and the page hears `notices.changed`; with the pages of this device in front the notice is shown.
- **Channels:** "Shares and invitations", "Account and security", "Urgent announcements" and "Other notifications", beside "Reminders", which the to-dos share. A later notice of one thing takes the place of the earlier one; two and more of one space lie in one stack.
- **Taken away:** what was read on another device, by a message or by `notices.keep`, but for what was shown in the last minute. The phone's own reminders are not touched.
- **A tap** leads to `/notifications/{id}`, as with a reminder, also when the app was not running. It goes through a name of the window that no other app can start (`.FromNotice`), and the id is checked before it is part of an address.

### Who reminds

The phone tells the server of which list it reminds (`asOf`) and from when on it does not (`until`: where a page handed over 100, the most there are, the time of the last). The server says only what the phone cannot know. `Reminders` keeps to the `until` that the server
has taken; while that is not known, as when its answer was lost or Google cannot be reached, the phone reminds of more and not of less. Where the server says a to-do whose time is there, the phone does not say it as well, and takes its own notice of it away.

### What a locked screen shows

Every notice is private and has a public version with the sentence of its group, word for word as in Core's `client/push`. **Whether a locked screen shows the one or the other is the person's choice**, in the system's settings, for all apps or for each channel. As Android
is at first, it shows the contents. An app cannot be stricter: every channel is made private too, but Android takes that from the system and the person alone and puts its own in its place (`PreferencesHelper`, read for Android 11, 14 and 16, and seen on 17). It is said all the same, as **a
channel cannot be changed once it is there**: one that is added is made by `SystemNotices.channel`.

## The bridge

`bridge.js` runs before any script of the page and offers `window.petalbookShell`. It speaks through the web view's own
message channel (`addWebMessageListener`), which is open to the app's one address only. `Bridge` checks address and main
frame again, and `Call` checks every payload before anything is done with it.

The object itself says `version`, the app's own, before any script of the page asks: one to four numbers with an optional word after them (`0.1.0-test`), 32 characters at most, the same as `app` in `shell.info`. The build stops at any other form.

| Listed | What it does here |
|---|---|
| `shell.info` | `{app, bridge, os, channel}`, and `engine` where there is one |
| `copies.list`, `copies.set`, event `copies.changed`, only where there is an engine | [Spaces kept on the device](engine.md) |
| `share.open` with `share.open.pdf`, `share.list`, `share.done`, event `share.waiting` | [Sharing](#sharing) |
| `downloads.state`, `downloads.show`, event `downloads.changed` | [Saving files](#saving-files) |
| `link.openExternal` | http, https and mailto, in the browser or the mail app. Never the app's own address |
| `theme.set`, `theme.colors` | [Light and dark, and the palette](#light-and-dark-and-the-palette) |
| `app.ready` | Taken, and nothing done with it: there are no updates of the interface yet |
| `app.shown` | [The start](#the-start) |
| `language.set` | [The language of the app's words](#the-language-of-the-apps-words) |
| `account.signIn`, `account.renew`, `account.reauthenticate`, `account.signOut` with `account.signOut.keep`, `signin.finish`, `signin.external`, event `account.changed` | [Signing in](#signing-in) |
| `update.store` | [The app's page in the store, or its update](#an-app-that-is-too-old) |
| `update.state`, `update.check`, `update.download`, `update.restart`, event `update.changed`, only in the build of the website | [Updates](updates.md) |
| `unsent.changed` | Taken, and nothing done with it: the page itself asks before a sign-out |
| `nav.bar`, event `nav.select` | [The bar](#the-bar-at-the-bottom) |
| `menu.choose` | [The menu of an entry](#the-menu-of-an-entry) |
| `reminders.set`, `reminders.settings`, event `nav.open`, only where there are two places | [Reminders](#reminders) |
| `push.state`, `push.enable`, `notices.keep`, events `notices.changed` and `nav.open`, only in the account's place | [Notices of the account](#notices-of-the-account) |
| event `insets` | [The edges](#the-edges-of-the-window) |
| event `keyboard` | [The keyboard](#the-keyboard) |
| event `keyboard.hardware` | [A keyboard on the desk](#a-keyboard-on-the-desk) |
| `nav.layers`, `nav.back.state`, `nav.page`, `nav.back.done`, events `nav.back`, `nav.backing`, `nav.back.gone` | [Back](#back) |

`statusbar.share` is not listed: the page has the whole window from the start, and the web view tells it of the system's
bars. `keyboard.frame` is not needed: from WebView 139 on the page notices the keyboard by itself.

The app's own script uses the same channel for a few things that are not in the contract: `document.starts`, so that a new
document begins without a bar and hears what covers it, and `back.went`
or `back.missed`, whether the page got the event `nav.back` in time; `file.fetch`, `file.begin`, `file.part` and `file.end`,
and the event `file.wanted`, for [files to be saved](#saving-files); `request.body` and the event `carries`, for [the requests of a sign-in](#what-the-page-asks-the-server-meanwhile); `field.entered`, for [the keyboard after a choice](#the-keyboard-after-a-choice). Where the web does not say `index` in `nav.page`, the place of the entry
in the history, the script adds it from `history.state.idx`. Without it the app could not tell a step on from a step back, or
know which picture is the one before.

## The bar at the bottom

As on iOS: the web decides whether it shows, which entry is on, how many are unread and what a press does. The app draws
it and reports every press, also of the entry that is on. It never selects one by itself. The five entries, their order,
names and icons come from Core's `navEntries.json` in the package; an app without that file has no bar and does not list
`nav.bar`, and the web then draws its own.

- It shows where the page is narrower than 768 dp and the web asks for it. The page says which entry is marked, 搜索 as well while the search is open. The keyboard lies over it: the bar stays where it
  is, is not pushed up, and is found neither by a screen reader nor by a key while it is covered.
- `room` in `nav.bar`: with `false` the page is told of the system's bar alone, with `true` the height of the bar counts
  also while a dialog hides it, so that the page behind holds still. Without it, the bar counts once it was shown.
- `updateReady` in `nav.bar`: a small dot on "Me", 8 dp in the accent color with a ring of the bar's, where the web's own bar has it. The entry's name then says so too. Without the field there is none.
- The names are in [the language of the page's words](#the-language-of-the-apps-words).

It floats over the page, drawn with plain views, in the colors of the web's palette and not the ones of the wallpaper ([below](#light-and-dark-and-the-palette)):

| Part | Measure |
|---|---|
| Capsule | 64 dp high with fully round ends, no line, a soft shadow. 16 dp from the window's sides, 12 in a window narrower than 360 dp, and 480 dp wide at most, in the middle. 8 dp above the system's bar |
| Behind it | The page fades into the bar's ground, from 48 dp above the system's bar, and is wholly covered from there to the window's lower edge, also behind the system's three buttons |
| Ground of the chosen entry | As wide as the entry (a fifth of the capsule without 8 dp), 56 dp high, corners of 28 dp, 4 dp from the capsule's edge |
| Icon | 24 dp, 10 dp from the top, filled where chosen |
| Name | 36 dp from the top. 12 sp, 14 dp at most however large the system's text is, semibold where chosen. If the longest name does not fit in its entry, all are smaller, 10 dp at least |
| Count | 16 dp high, 6 dp from the top, over the icon's upper right |
| A press | A ripple in the shape of the chosen entry's ground |

`insets.bottom` counts 80 dp for it over the system's bar: 8 under it, the capsule, and 8 above. Only the capsule takes a finger;
beside it, also beside its round ends, the page does.

The screen's round corners come from the system (`RoundedCorner`, from Android 12 on; before, there is no saying). Where one would cut the
capsule or come nearer to it than 8 dp, the capsule stands further in on that side. No device and no measure of one is in the code: `BarPlace`
works all of this out, and its test has made-up windows and corners.

The ground of the chosen entry fades in and the one before fades out, in 200 ms by the web's curve for what moves (`cubic-bezier(0.32, 0.72, 0, 1)`), as the page fades. With the system's animations
off it is there at once.

Where the web slides one page over another, and one of the two has no bar, the bar goes with the page it belongs to, as Core's
own bar does in a browser (`BarSlide`). How long and by which curve the page says itself (`ms`, `curve`; `Pace`). Where it says neither, or what cannot be (`ms`
outside 100 to 1000, not four numbers, a first or third one outside 0 to 1), it is 320 ms and `cubic-bezier(0.32, 0.72, 0, 1)`. Under a page that is opened it gives way by a
third of the width, 10 % darker, and is seen as far as that page does not cover it; back is the same the other way round. The bar
of a page that comes in over a document moves the whole width with it. Turned round halfway it goes on from where it is. Between
two pages that both have it, it stays. `nav.page` says which way a page goes and when it began (`how`, `began`); where it says neither,
nothing goes with the page. The motion is seen later than it began, by 30 ms or by 300 where the page is
slow: the bar starts with the web view's first new picture after it, and moves only in frames in which there is another one (`PageStep`). By the finger, the bar is part of the page's
[picture](#back) and follows it.

Where the web does not slide (after typing, for a dialog, where a page takes another's place in the history), the bar goes in or
out over the window's lower edge, as a sheet: up in 320 ms and down in 250 (`cubic-bezier(0.32, 0.72, 0, 1)`). On its way out it takes no finger and a screen reader does not find it. With the system's animations off it is there or gone at once. Under the keyboard it
stands still: that moves over it and off it (`BarMove`). In the search the page leaves the bar there, with 搜索 marked. On other
pages it takes the bar away while one types, and asks for it again only once it has heard that the keyboard goes; the app does not wait for that, or the place would lie open. It puts the bar
back as the keyboard begins to go, if the page wanted it before and has not opened another page or a dialog since. If the
page has not asked for it 2 seconds after the keyboard has gone, the bar goes again (`BarWish`). The names have at least 4.5:1 against the ground and the icons 3:1; `BottomBarTest` counts it.

## The menu of an entry

A press on New is sent as `nav.select`, like every other. The page then asks with `menu.choose` for the menu, and hears what was
chosen, or `{id: null}`. What is in it, its order and its words come from the page; the app knows none of it. The menu stands over
the entry it was asked for, which looks pressed for as long. There is one only where there is a bar: without it (from 768 dp on, or with
a keyboard) the call fails, and the page draws its own. The app has no bar at a side.

It is drawn by the app (`ChoiceMenu`), with plain views in a `PopupWindow`. The system's `PopupMenu` was not taken: it has no second
line for what a choice does, and its ground, corners and place are the device's, beside a bar that is ours.

| Part | Measure |
|---|---|
| Menu | 200 to 320 dp wide, wider with large text, corners of 16 dp, in the bar's ground, 10 dp over the capsule, 12 dp from the sides and clear of the camera. What does not fit scrolls |
| A choice | 56 dp high at least; label 16 sp, detail 13 sp, each on two lines at most |
| Icon | 24 dp, with large text as much larger as the label, 1.5 times at most. Material Symbols as in the bar (`note_add`, `edit_note`). Another name shows none, and the words stay in line |
| Disabled | 38 % of the color, and cannot be pressed or reached by the keys |
| Opens, closes | As the web's menus on a phone. It grows out of the entry from 60 % in 320 ms (`cubic-bezier(0.32, 0.72, 0, 1)`) and fades in; it draws back to 85 % and fades out in 200 ms (`ease-out`). On its way out it takes no press or key and a screen reader does not find it. With the system's animations off, and where the window is turned or the app left, it is there or gone at once |

- **One answer to each call** (`MenuTurn`). `null` where it closes without a choice: a press beside it or on the entry, back, Escape, the app
  left, the window turned or of another size, another theme, another page, a dialog that hides the bar, New no longer allowed (`canCreate`), a new document, a page that asks again.
- While it is open its window has the focus: back and the finger's gesture close the menu alone, and a press beside it does nothing else.
- A second press on New before the page has asked is not sent, for 1.5 seconds at most. The page would take it for the wish to
  close, and the menu would come up with nobody waiting for it. If another entry is pressed in that time, the page has gone on, and what
  it had asked for is answered with `null` and not shown.
- Refused (`denied`): no choice, more than 20, two with the same `id`, a missing `id` or `label`, another type than agreed (an icon of another type is only left out), an entry that the bar has not.
  An `id` has 200 characters at most. Label and detail are cut after 200 characters.

### The keyboard after a choice

The press was the app's and not the page's, and the web view brings up no keyboard for a page that was not touched. It does put
the cursor into the field. So the app brings the keyboard up itself (`FieldWait`), and only then:

1. A choice was made. The app gives the web view the focus, and its script waits for the first field the page enters, for 5 seconds at most.
2. The app asks for the keyboard as soon as the web view says that it is in a field. One request is not enough: the web view may take
   the keyboard away again within 0.1 seconds. The app looks every 0.1 seconds, and stops when the keyboard was up twice in a row, or after 1.5 seconds.

A touch, back, another document or leaving the app ends it. Without a field, and after a menu closed without a choice, no keyboard comes.

## The edges of the window

The page fills the window to all four sides, behind the clock, the camera and the system's bar.

| WebView | Who keeps clear |
|---|---|
| 144 and later | The page: the web view tells it of the bars (`env(safe-area-inset-*)`) |
| 140 to 143 | The app: it keeps the bars free around the page, in the page's color, and takes them out of what the web view is told. The page has the same size with the keyboard as without |
| Before 140 | Nobody: the app asks for an update of the WebView in place of the interface |

The system's insets go on to the web view unconsumed, the keyboard's too, with [one exception](#the-keyboard): the page then makes room for the keyboard by
itself. `insets` tells the page in CSS pixels what covers it; `bottom` counts the app's bar, and is 0 while the keyboard
is up. Less than 120 dp of keyboard is the strip of one on the desk, and the bar stands above it.

All of this is worked out in one place, `Edges.of`. The smallest width of a window is 320 dp. In a split screen
that gives it less, Android cuts it off.

## The keyboard

The web view tells the page of the keyboard only when that has arrived. `keyboard` says it before anything moves, so that
the page can move along: the height it will have, how long it takes, and the curve. The form is in Core's
`docs/design/apps.md` §7.8. The app changes nothing for it: the web view keeps its size, and nothing is pushed or scrolled.
`began` is the time at which the system started the movement. The message needs a while to the page, and the page makes up
for it on the way down.

| What the system does | What the page is told |
|---|---|
| Moves the keyboard in or out | The height at the end, as the movement begins. The duration counts the speed the person has set for animations |
| Turns it back on the way | The new end. The last message counts |
| Changes its height without a movement, or animations are off | The new height, duration 0 |
| Lets a finger lead it | Nothing on the way, as nobody knows where it ends. Then where it came to |
| Says it is gone, without a movement | Nothing for 100 ms, as it may be back at once while a phone turns. Then 0 |
| Shows it floating | Nothing: it covers no edge |
| Says a height that cannot be | Nothing until the right one is there, with the duration 0 |

The last is a fault of Android 11. If the keyboard was closed while the phone lay on its side, the next one upright is said to
be some 800 of 914 dp high until it stands. The page would have next to no height for that time, and WebView 147 left it
shifted by the keyboard's height at times. So in an upright window of 600 dp and more, a keyboard of more than two thirds of
it counts as none (`isKeyboard`), for the app, the page and the web view.

The system gives its curve as a function without a name. `Curve.of` compares it with those that Android uses, and says
`system` where none fits. `KeyboardMotion` has all of this without a view, and its tests.

### A keyboard on the desk

With one connected, none comes on the screen. `keyboard.hardware` says `{present}` to each document once, and again on each
change. It is the system's own `Configuration`: a keyboard with letters (`KEYBOARD_QWERTY`, which leaves out volume keys, a
remote and a headset) that is not folded or slid away (`hardKeyboardHidden`). It is read when the configuration changes, which
loads no page, and when the app comes to the front (`DeskKeyboard`).

## The language of the app's words

The app's own words are in the language of the page's, which the account may set and which can differ from the system's: the page
says it with `language.set` at every load (Core's `docs/design/apps.md` §7.6), and another language is another load there. That
holds for the bar's names and their accessibility names, the app's own notices, cards, messages and the list of downloads, and the
reminders' channel and locked-screen word. They change as the call arrives, without the activity or the page being made anew.

The last tag is kept, one for both places, so that the next start has it before there is a page. Before the first one, and for a
language the app has no words in, the system's order of languages decides. Every word is read through `Context.words` (`Words`);
`WordsTest` holds that.

There are three: English, Simplified Chinese (`values-zh`) and Traditional Chinese (`values-b+zh+Hant`). Android goes by the script,
also where a tag only implies it: `zh-TW`, `zh-HK`, `zh-MO` and every `zh-Hant` get the Traditional words, and never those of
`values-zh`, so no folder for a region is needed. They have Taiwan's words, the same as Core's interface. A new word goes into all
three files; `WordsTest` compares them.

What the system draws stays in the system's language: its question about notices, the sheets for sharing and for files, the web
view's own dialogs and menus, the app's name under its icon.

## Light and dark, and the palette

What the app draws itself has the colors of the palette that is chosen in the web, and changes with it. None of these colors
is written in the app, but for the default palette, which it has before the page has said any. The page says them with `theme.colors` (Core's `docs/design/apps.md` §7.2): both forms, light and
dark, ten colors each, at every load and as soon as another palette is chosen.

| Color | Here |
|---|---|
| `ground` | Behind the page: at a start before it is drawn, at an edge being dragged, under a page that slides, around the page where the app keeps the edges free; the app's own page that says what is missing |
| `text`, `muted` | Words and quieter words: of the menu, a message, the list of downloads, a card, the app's own page. `muted` is also every entry of the bar that is not chosen, and the icons of the menu |
| `accent`, `onAccent` | The ring that waits, the button of a message, and the filled button of the app's own page with what is written on it |
| `bar` | The ground of the capsule, of what the page fades into behind it, and of the menu |
| `chosen`, `onChosen` | The capsule of the entry that is open, and its icon and name; where a press shows on the bar |
| `danger`, `onDanger` | The count on an entry |

The grounds of a sheet, of what floats, of a quiet button, and a hair line are not among the ten: `Look` makes them of
`ground` and `text`, in Core's measures, so they go with the palette too.

**The message is taken whole or not at all** (`Palette.read`): exactly `light` and `dark`, in each exactly the ten names,
every value `#` and six digits of sixteen in small letters, as the contract writes them; large ones are refused. Anything else is answered `denied`, and the colors stay as they are.

**Which form** is drawn is what `theme.set` says, and with `system` what the system has (`Look.of`). The app has both, so it goes
from one to the other without the page. `theme.set` is kept, and from Android 12 on the system is told as well.

**A change** goes over in 200 ms with `ease-out`, each color straight to its next, as the page's own does: there a picture of the old
colors fades out over the new ones (`Fade`, with the time and curve of `Moving.THEME`). The app begins as the call arrives; the contract accepts a picture or two beside the page. That holds for another palette, another theme and the system's
change of light and dark alike. With the system's animations off, or while the app is not in front, the new colors are there at
once. The icons of the status bar, and the strength of the capsule's shadow, are the new form's from the first moment. What stands goes over: the ground, the bar, the app's own
page and a message. A menu, the list of downloads and a card are windows of their own, over a page that nobody can press meanwhile: where the web says other colors under one, it keeps
those it was opened in, and the next one has the new ones. (When the system changes light and dark, menu and list close, as they did.) The pictures of pages are dropped, as they show the colors before.

**The last colors are kept** with the theme (`KeptLook`), and the first frame the app draws at the next start has them, before there is a page.
They are the device's and not a person's: the web keeps the palette in the page's storage on this device, not with the account, and the
page says its colors anew at every load. After a sign-out that keeps nothing the page's storage is empty, the page that then loads says the default palette, and
the app goes over to it; one that keeps what is on the device keeps the palette in the page, and so here. The one color of the ground that an earlier build kept is not read: the first start after it has the default palette until the page speaks. Before the page has ever said any, the app has Core's default palette, which is what it had written in it
before; `PaletteTest` holds that, and names the four places that differ by a little.

**The start does not follow the palette, and by the contract it is not to:** the system's start screen and the app's own that goes on from it have the brand's
color in every palette ([The start](#the-start)). Behind them the window already has the last colors, so that the page is on the right ground as the mark goes.

**Not from the palette**, each for its reason:

| What | Why |
|---|---|
| The app's icon, and the mark with the name on the app's own page (`logo_light`, `logo_dark`) | The brand's, in every palette. The name is dark or light with the form |
| Shadows: of the capsule, over the page behind one that slides, behind a sheet or a card | Black at a part of its strength: a shadow has no color of a palette |
| The ground and the mark of the start (`colors.xml`) | The brand's, above |
| The web view's own dialogs (`confirm`, `alert`), the system's sheets for sharing and for files, a toast | The system draws them |

## Back

Only the page knows what back would do. `WebView.canGoBack` leaves out steps that were made without a touch, and
`WebView.goBack` jumps over them, so neither is used. The contract is §7.6 of Core's `docs/design/apps.md`.

- **The page tells the app** `nav.back.state` `{does, asks}` at the start and on every change. `web`: back closes something
  in the page. `shell`: it leads to another page. `none`: there is nothing, the app has no part in back, and the system shows
  where it leads and leaves the app. `asks`: the page would ask first. A new document, or the end of the page's process,
  counts as `none` until it says otherwise.
- **Home, Notifications and Me** begin anew: at Home the page says `none`, whatever pages the history has, and back leaves the app. At the
  other two it says `web` with no layer open: back leads to Home, which takes the place of the page, and nothing goes with the finger.
  `nav.page` calls these three `first`: the app then draws no page before them, also in the moment before `nav.back.state` has followed.
- **Every back has a number.** The app sends `nav.back` `{n, began?}`, with `n` one more each time for as long as it runs, also
  over a new document. The page answers each with `nav.back.done` `{result, n}`, in order. An answer to any other number than
  those that are waited for changes nothing. A web that knows no numbers gives one answer for all that wait.
- From Android 13 on this is a callback that is registered only while back is the app's; before, the back key.
- **A page that is busy** has a second to go back; after that the press is no longer its own, and if the page says nothing for
  half a second more, the app goes to the background. While it takes none, further presses are
  sent too, and have no longer than the first. Once it took one, the next has a second of its own.
- With the keyboard up, the first back only puts the keyboard away. That is the system's, and nothing is registered anew
  meanwhile: it would take that back away from the keyboard.

### With the finger

Android tells an app how far the finger is from Android 14 on. Before that, with the three-button bar and with a key, back
simply goes back.

What counts is what the page had said when the finger came down: a touch can close a menu.

| `does` | What goes with the finger |
|---|---|
| `web` | The page's own layer. The app sends `nav.backing`, and the last progress again every 300 ms while the finger rests |
| `shell` | The page, off a picture of the page before. The finger's own place is used; the system's progress comes some 150 ms after it |
| `shell`, no picture of the page before | The page, a small part of the way, over a plain ground |
| `shell`, no picture of the page itself | Nothing: it would be blank once the finger lets go. So it is while a page may still slide in (twice its `ms`: 0.8 s with 400), and for one that shows a secret; and for a finger that comes down within 1 s of a tap, as that may have opened a page that has not said so yet. `nav.back` goes without `began`, and the page draws its own way back. Until that is done nothing else goes with a finger: twice the `ms` of the page after `arrived`, 4 s at the most |
| `shell`, `asks` | The page, 16 dp at most, and back to its place |

The page before stands as it does under a page that slides: a third of the width aside and 10 % darker. Once the finger
lets go, the page goes on or comes back in 200 ms (`cubic-bezier(0.22, 1, 0.36, 1)`), in 150 where it only gave way as it
would ask first, and the picture over the page that has arrived fades in 150.

From 768 dp on nothing goes sideways: the page fades. With the system's animations off nothing is drawn at all, and
`nav.back` goes without `began`.

Once the finger lets go, `nav.back` is sent at once, with `began` if a finger moved something. The page goes on out of the
window as a picture, while the web view stands in its place under the picture of the page before, and that is lifted when
the page says `arrived`, or 4 s after its `nav.back`. `stayed` and `asking` bring the page in again. A second back in that time
is sent and not drawn. The picture then waits for the answer to the last one, but no longer than its own 4 s. If only the
first led to another page, the picture is lifted all the same: what was left does not come in again. A back that a busy page
did not get in time is not waited for. A second back never leaves the app: where nothing is before any more, it does nothing.

Once the picture, or the plain ground, has faded, the app sends `nav.back.gone` `{n}` with the number of the back that
the picture was for, so that the page may scroll and move again. It is sent once, and not
after `stayed` or `asking`. If the app went to the background meanwhile, it is sent when it comes back. After a back for something
in the page it is sent at once: the page may take it for one to another page by then, and would wait for a picture's end. A web that does not know the event ignores it.

Where nothing is drawn there is no such time: of two quick presses on the second page, the second leaves the app.

A finger that comes down on the picture is kept from the page, which may have another thing at that place. Once the
picture is lifted it goes on in the page: it scrolls from where the page is, and never presses.

A turn, a split, another size, light and dark, a new document and the end of the page's process end the gesture and take
everything away that lies over the page.

### Pictures of pages

`Pictures` keeps at most ten, at half the width and height, in memory only: 2.5 MB each on a phone, some 25 MB in all. Ten, because who goes back page
by page past the last picture sees a plain ground under the finger instead of the page before; with five that was soon reached. When Android asks for memory, all are dropped. One is taken when a page has
come to rest and when a finger comes down, but not while a page may still slide in (twice its `ms`), nor with the keyboard up or a layer open. All are dropped when `scope`
or the size of the window changes, and when the app goes to the background. Light and dark, the language and the person are
all in `scope`.

**A page that shows a secret once** says so with `private` in `nav.page`. No picture of it is kept, and the plain ground
stands for it. The system's list of recent apps must not keep one either, but a person must be able to take a
screenshot of their recovery codes:

- **Android 13 and later:** `setRecentsScreenshotEnabled(false)` while such a page is there. Screenshots still work. Who goes
  straight from the page to the recent apps still sees it there: that is the window itself, not a picture that is kept.
- **Android 11 and 12: not kept out.** Only `FLAG_SECURE` exists there, and that forbids screenshots too. Setting it only as the
  app is left was tried on Android 11, in `onPause` and as the window loses the focus: the picture that the system stored
  showed the page in half of the cases and more. So nothing is done.

### Where it is

`Back` knows the state and the presses, `BackGesture` the order of things, `BackMotion` what it looks like, and `Pictures`
which picture is whose; none of them needs Android. `BackStage` draws, `Camera` takes the pictures.

## Signing in

The web's own page draws the sign-in, and the app has a credential of its own: Core's `docs/design/apps.md` §7.2 and `docs/api.md`, "The sign-in of
an app". The person sees one sign-in. The page is told what became of it, and never a secret, a token or a code.

| | Where it is | |
|---|---|---|
| Refresh token | One file in the app's private folder, encrypted (AES-GCM) with a key that the Android Keystore holds and never gives out | `Vault`, `SealedFile`, `Account` |
| Access token | In memory | `Account` |
| The secret of an open sign-in, what belongs to a provider's | In memory: an app that is ended begins anew | `AppSignIn`, `ProviderRequest` |
| The page's session, 24 hours at most | The web view's cookies. `HttpOnly` keeps it from every script, `__Host-` ties it to the one host | `SignIn` |

`SignIn` is the one place that knows how the app gets and holds its signed-in state. None of it is in a backup, in a log or in the text of an
error. `/api/app/…` and `/oauth/…` are refused to the page, however they are written.

- **The key asks for no fingerprint and no lock screen,** so that a change of those does not end it. If it is gone all the same, or the file came from
  another device, nobody is signed in: the page asks for a sign-in, and unsent text stays. A keystore that does not answer for a moment is "no network", not "nobody"; a sign-out meanwhile
  is written beside the file, and the server is told later.
- **A key that is broken for good does not always say so,** above all before Android 13. So when a key fails without a reason, the app makes a new one: if that fails too, it is the
  keystore, and all stays as it is; if the new one works and the old one still does not, nobody is signed in. The next sign-in gets the new key, which must first have
  opened what it sealed. The old file is set aside, and if it can be read one day, the server is told that its sign-in is over.
  Somebody who signs out before that ends the page's session on the server, but the device stays in their list there until it expires or they take it away.
- **Whose stored data is on the device** is kept beside the credential, also of somebody who was signed in by the page's own session, and also where nobody can say who it was, or it was more than one person. When somebody else signs in, it goes, but for text that no server has.
- **One renewal at a time.** All that asks the server for the credential runs on one thread. The new refresh token is on the disk before the access token that came
  with it is used; the server takes the one before until then. So an app that is ended at any moment in between is still signed in.
- **No device on the server that this phone does not know of.** Before the server is asked to complete a sign-in, the app writes its file once, unchanged: if that fails, for want of room or of a keystore, the sign-in fails before there is a device. If only the
  writing after the answer fails, the app keeps the tokens in memory and tries again; after a minute it gives up and has the server end that device. Only the new tokens of a person who proved who they are stay in memory until they can be written: the ones before are no longer good.
- **Only the server's own word ends a sign-in:** `invalid_grant`. Where it does not say why, or the reason may pass, the page asks for a sign-in but the token is kept, and tried at the next start. An answer of something on the way, or none, changes nothing.
- **Clocks:** how long a token holds is measured from its arrival, with a clock that nobody sets. Only the age of the page's session at a start of the app goes by the
  clock on the wall, and where that makes no sense the session is made anew.

The page's session is made anew when the page asks for it (`account.renew`), and by the app itself some hours before its end.

### What the page asks the server meanwhile

While a sign-in is open, the few requests that belong to it (`Route.signIns`) go with its secret in a header. A page must not have that, and the web view neither lets the app
add it nor shows it what a request carries. So `bridge.js` hands the text of just these requests to the app, which sends them itself. The app
decides again by itself: only while a sign-in is open, only for the listed method and path, each text for one request. A script that hands over something else, or names a text it did
not hand over, gets what it would have got anyway: its request goes without the secret. One that would make a session never does: that would be a browser's session, which
lasts longer and belongs to no device. The app answers in the server's words that the sign-in has expired, and the page begins once more. Everything else, every write to a note among it, is the web view's as before.

### Over another site

A provider or single sign-on opens in the person's browser over the app: an Auth Tab where their default browser has one, else a Custom Tab, else an
ordinary page of it. `Browser` does it with plain intents; the library for it would bring nine others. Without any browser the page says that it did not work. The page itself never leaves.

The way back is `https://<server>/app/callback/android`, an App Link. **Any app can open `ReturnActivity`, so an address counts only if** a sign-in is
open, it is exactly that address, `state` is that of this sign-in, `iss` is the server, and nothing is in it twice. What does not fit an open sign-in changes nothing, and the browser stays in front.
`Outside` holds what is open for the whole app, not for one window: Android may take the window away while the person is in the browser. What comes back then is kept for the next window, whose page looks once more who is signed in. If Android ends the whole app
meanwhile, the sign-in begins anew. One answer has no `state`, as the contract has it: `error=expired`, by which the server says that it has forgotten the sign-in. Another app can send
that too; it ends the open sign-in, and signs nobody in. The code
is of use only with the verifier (PKCE) and the secret, which are nowhere but in the app's memory. An address counts once.

**No sign-in open** (`LateReturn`): Android has ended the app in between, or it is an old page of the browser's. If the address is exactly the server's way back and `iss` the server, the app comes to the front as it is, and where
nobody is signed in it says once "This sign-in is no longer valid. Sign in again.", however often it was pressed; the words go when somebody signs in. Nothing of the address is shown, stored or logged, the server is not asked, the page is not loaded anew. It says
nothing where it is not sure that nobody is signed in: while the keystore is away, and where the server refuses the sign-in without a reason that ends it for good, so that the page asks for a new one although the token is kept.
Another app or a link on some page can bring this about too; they gain no more than by opening the app.
A sign-in by password counts as open from its beginning until it is done, given up or 30 minutes old, and until then such an address is ignored. On a server without a sign-in for apps the app does not know of it, and the words may come while somebody types; nothing is lost by it.

Android gives such a link to the app only where the server names the app and its certificate in `assetlinks.json`. PetalBook's server does it when it is started with
`--android-app package:sha256`. **Until the official server has the fingerprint of the key the app is signed with, a provider's sign-in ends in the browser** and does not come back; signing in
with a password or a code by email needs none of it. Passkeys need the same, and are not offered.

**Known: in a Custom Tab the way back needs a tap.** It concerns Chrome where it has no Auth Tab; others built on it were not tried. Somebody who is signed in at the provider already comes back without touching anything. Chrome then
does not open the app: it stays on the server's page "Return to the PetalBook app to continue", the app goes on waiting, and beginning again ends the same way. One tap at the provider avoids it, and an Auth Tab does not have it.
The app cannot change this; the server's page can. With a made-up page in its place, a link with the same https address stayed in Chrome also after a tap, and an `intent:` address that names the package opened the app.

### From before, and older servers

A server without `/api/app/signin` (404): the page signs in by itself, and its ordinary session is all there is, as before. For a provider the app says that it does not support this way of signing in yet.

A server that had a sign-in for apps and loses it, by a setting or by going back to an older version, does not sign anybody out: only its own word does that. Whoever is signed in through the app
finds that the page cannot be reached, and no sign-in, until the server has it again. Then all is as before.

Somebody who was signed in like that when the app was updated stays so until the server ends the session; the contract says nothing about it. Then the page asks for a sign-in, with unsent text untouched, and that is the
app's own. As long as there are both, the page's session is left alone, and a sign-out ends both.
If they, or somebody else, begin another sign-in and leave it, they are signed in as before. The app remembers that session in memory only: if Android ends the app in the middle of the other sign-in, they have to sign in again, and the server
keeps the session until it expires. Unsent text stays.

### An app that is too old

Every request that the app makes says which app it is, `PetalBook-Client: android/<version> (os android)` (`Client`): of a sign-in, of its renewal, for a file, and by the engine, which adds its own version. What the page says in a request that [the app sends for it](#what-the-page-asks-the-server-meanwhile) stays where it names the same version.

A server can refuse an app that is too old for it: Core's `docs/api.md`, "An app that is too old". For the app such an answer, 426 with whatever word, means "not now" and nothing else. Nobody is signed out, no text and no copy goes, and what waited is sent once the app is updated.
A sign-in that is refused so is `refused` with `client_too_old`, or `interface_too_old` where the server says that.

`update.store` opens the app's own page in Google Play, or on Google Play's website where that app is missing or off, by the name of the package alone. It takes no address from the page or from a server, and is `failed` where nothing can open either. The build of the website never leads there, but to [its own update](updates.md#for-the-page).

### Signing out

The page asks its own questions first, about text that was not sent among them, and nothing is cleared before it has the answer: a person who cancels loses nothing. Then it calls `account.signOut`.
First of all the [spaces kept on the device](engine.md#whose-it-is) are deleted, which is refused where something of them would be lost. That a sign-out was asked for is on the disk before it (`wanted`), so a start of the app takes it up again before a page of the account is open, [without losing what is unsent](engine.md#signing-out-with-something-unsent). `changes: 'leave'` is not noted, as it deletes nothing there: an app that is ended before it is out is still signed in.
The app is signed out at once, **with a network or without:** the refresh token stays in the encrypted file only to be revoked, and goes when the server has heard of it. That is tried at once, at each start and when a network comes. In a sign-in that is not finished it ends that
alone; who was signed in before stays so. Signing out in the very moment in which a sign-in is completed ends that sign-in.

Then `SigningOut` goes on in steps, each on the disk before the next begins. `ASKED` is for a page that signs out itself (`POST /api/logout`: an older one, or after one's own account was deleted):

| Step | Means | After the app was ended in it |
|---|---|---|
| `ASKED` | The page has asked the server. Ends when the cookie is gone or is that of another sign-in | Goes on |
| `CLEARING` | The session has ended | Clears before anything is opened |
| `WRITING` | All is cleared, but the web view writes that to the disk seconds later. Ends after 30 s | Clears the page's store once more, unless somebody has signed in since and the text was kept. The word of who is signed in now stays |

If the same cookie is still there after 20 s, or after a start, the answer was lost. Then the page asks the server (`GET /api/session`), again and
again until it hears something: a person who signed out is cleared away, and one who is still signed in stays. Time alone decides nothing. The session of a deleted account counts as signed out of. Somebody
who has signed in meanwhile stays signed in, and what the one before left is cleared, but for the passes of links to single pages. What Android saved of the window before a sign-out is not opened after it.

What the window itself keeps of a person goes at the same moment, also where somebody else signs in while the page stays: the pictures of pages, one that lies over the page just then, an open [menu](#the-menu-of-an-entry), the list of downloads if it is open, and the message about a file. `OfPerson` names all that `Shell` itself holds, and a test asks about each new field of it.

Cleared in both cases is also the list of [downloads](#saving-files) with what is still coming. The copies of [chosen files](#choosing-files) go with the page. **Files that were saved stay** in the
phone's Downloads: they are the person's.

**Where the server has ended a session, nothing of that person is shown from the moment the sign-in page is up**, or the app cannot say who is there: the message, the open list and the pictures go, and the list of
downloads is hidden (`Forgetting`, `OwnedDownloads`). Each download is noted with the device that saved it. The server gives a device to one person only, and the app has it with the sign-in itself, so somebody who signs in
never sees the list of the one before, also where the server's word on who has signed in is lost (`GET /api/session`). Once it says so, the list of somebody else goes, with what is still coming of it, and what the new person has
saved meanwhile stays. The same person finds the list again: as the same device at once, else once the server has said that it is they, if it had said so before too. What a guest saves on a page that is open to all is given to nobody who signs in.
From the sign-in page nothing leads back to the one before: not a page that is open to all, not back to the page they were on where the server has refused their credential and the app still keeps it, and not a sign-in that was begun and left on
another page. A message that names nothing of theirs stays: that a sign-in came back too late is said on the sign-in page.
A download that still waited for others does not begin with the session of the next person. The app asks again with each document, on its return, when a network is there, and
every five minutes. On a server without a sign-in for apps there is no device: there the list goes with each sign-in.

Cleared are all cookies, the page's `localStorage` and `sessionStorage`, its databases and caches with the server's last answers, the web view's cache, the pictures of pages, and the history: a new web
view opens the sign-in page. `signout.js` clears the page's `localStorage` before any script of the page runs.

**The server's last answers**, which the interface keeps in a database of its own, go before a page is opened, whatever else is kept, and at the next start where the app was ended before that (`Sweeping`): whoever opened the app next without a network would be shown them. Two things see to that:

- `signout.js` takes `pb.signedIn`, the word of who is signed in, out of `localStorage` before any script of the page runs. Without it the interface shows none of what it keeps. A start in `WRITING` does it again, as the web view writes that to the disk only seconds later.
- `answers.js` deletes all databases, caches and service workers of the address. Android clears these only together with `localStorage`, where the unsent text is. So a page does it that the app answers itself at `/device/answers`, in a web view that is never shown and never asks the network. (A page given to the web view as a text may not ask for its service workers.)
  A service worker that answered for every address would be asked in the app's place, and this would fail; the interface has none.

It is tried once, for 3 s at most. At a start the start's picture stands over it, later a mark that something is under way. Then the page opens in any case, also without a network. `sweeps` stays on the disk until `answers.js` has said that all is gone, and each start tries again. Once somebody has signed in, nothing of this is done any more: what is there is theirs.

**The word of whoever has signed in since stays.** What the one before has left is cleared in the new person's page, and again at each start until 30 s have passed without the app being ended: it may not be on the disk. By then `pb.signedIn` is the new person's, and a start
without a network that does not find it says that PetalBook cannot be reached, and has the interface drop what it keeps. So `signout.js` is told whom the app knows to be signed in (`Who.user`), and leaves `pb.signedIn` where it names exactly that person. Where the app cannot say who is there, or the sign-out has not come to `WRITING`, it goes as before.

**Text that no server has** is as the page says in `keep`. `true`: some stays, so the page's `localStorage` is left as it is until somebody else signs in, but for `pb.signedIn`; the page has already taken away what the person gave up. `false`: nothing is left that anybody wants, and all
goes. Where the page says nothing, and where another person signs in, drafts that the server has not confirmed, their source, quick notes, drafts of templates, unsent changes to to-dos and what was done with shared content stay, and the rest goes: the web shows them to their owner alone.

**A session that ended on the server clears nothing:** the web says why, and the text is there after the next sign-in.

## Choosing files

A file input opens the system's chooser, which needs no permission (`Choosing`). It is asked for the types the page names; for endings that it knows no type
for, such as `.md`, for every file, and the page checks. Where all that is asked for is pictures, the camera is offered beside it: the system's camera app
takes one picture, into a file of the app's. Every way out answers the input, also back, cancel and an app that fails, so that it can be pressed again.

**An upload is whole or does not begin.** The web view believes the size that another app names. So the app compares it with the file itself, and
where the two differ, or there is none, as with a file that is still in a cloud, it copies the file first, and says so after half a second, with
"Cancel". A stream that breaks off, or a phone without room, gives no file and a message. The copies are in the app's cache until another page is loaded, the
app starts or the person signs out.

Another app cannot name a file of ours: its answer must be a `content:` address of another app's (`Picking.isAllowed`).

## Saving files

The web view saves nothing itself. What the person saves goes into the phone's Downloads, without a permission (`Downloads`, `Saved`).

| Where the file comes from | How |
|---|---|
| The server: a link with `download` to `/api`, or one that opens a file of a page | The app fetches it, with the session |
| The engine: the same links to `/device/api`, as for an export | The app reads it from the engine, without a network and without a session |
| The page: `blob:` and `data:` | `bridge.js` hands it over in parts. The page's policy forbids to read a `blob:` address, so the script remembers what the page made one for |

- **The session goes to our own address alone.** The address is compared as everywhere, no redirect is followed, and steps of a sign-in are not fetched.
- **Half a file is never seen as a whole one.** The system keeps a file hidden from everybody until the app says that it is complete, and that is said only when
  the size is right and all is on the disk. What fails or is cancelled is deleted at once; what is left after the app was ended, at the next start.
  Where the server names no size, only a break of the connection can be noticed.
- **A download lives as long as the app does.** In the background Android may end the app; the list then says that it was stopped, and "Try again" begins anew.
  Going on by itself would need a permission for notifications and a service, and is left for later.
- The name comes from the server, else from the link; without a path, control characters or marks that turn the direction of the text, and no longer than
  200 bytes (`FileName`). The system adds a number to a name that is there already, and the app does after some thirty of them.
- After 30 s without a byte the app gives up. The list then says why: no connection, no room, signed out, not there any more, or refused.

A message over the page says that a download begins, is done or has failed, and leads to the list. The list is the app's own, at the lower edge
(`DownloadsSheet`): cancel, try again, open, share, clear. `downloads.show` opens it, and closes it where it is open. It holds the last 50, without what is
in the files. Another app gets the right to read a file only as the person opens or shares it.

The message rises into its place in 200 ms (`cubic-bezier(0.22, 1, 0.36, 1)`) and goes in 150; the next takes its place at once. The list comes up
in 320 ms and goes down in 250 (`cubic-bezier(0.32, 0.72, 0, 1)`), and a row that comes or is gone opens or closes its room in 200 (before Android 14 the system also moves the list's window to its new place, which an app cannot switch off there). With the system's
animations off, and at a sign-out, they are there or gone at once.

Message, list and the word that a file is being read (`Card`) take their look from Core: the grounds of what floats and of a sheet, corners of 20 and 14 dp, no
lines. The system's buttons stand on the list's own ground; before Android 15, in the light form, on black, as Android 11 keeps them white there. What can be pressed is 48 dp high, 16 dp from the sides and at least 12 dp from the next. A name that is too long is cut in its middle, so that its
ending stays. With large text the button of the message stands under the words.

**Known in Core:** in a narrow window the icon in the top bar does not appear with the first download, only after the page is loaded anew. The message is
there in any case; for one that ended in the background, once the app is in front again.

## Sharing

The contract is Core's `docs/design/apps.md` §7.11. Nothing of it needs the engine.

**From PetalBook.** `share.open` opens the system's sheet with one of three things, and PetalBook itself is left out of the sheet:

- text or an address, the address on a line of its own; only http and https.
- files of the pages, and the export of one page. The app fetches them as the page would, with its session, into `cache/sent`: all of them or none, 20 at most, 100 MB
  together. The other app gets the right to read these and nothing else. The folder is emptied at the next start, after a day, and at a sign-out.
- the page shown as a PDF, made from its print layout: A4, or US Letter where the region uses it, light also when the app is dark. The answer comes only when the file is
  whole; else there is no file and the answer is `failed`.

A downloaded file is shared from the list of downloads, as before.

**The PDF uses what Android does not document.** `WebView.createPrintDocumentAdapter` is made for the system's print dialog. To write its pages to a file without the
dialog, `app/src/main/java/android/print/PdfFile.java` extends the two callbacks of `PrintDocumentAdapter` from within the package `android.print`, as their
constructors are not public. A later Android may refuse this. The app tries at the start whether the classes can be made, and lists `share.open.pdf` only then; a
failure later leaves no file and answers `failed`. The documented ways are the print dialog, where the person chooses "Save as PDF" and no sheet follows, or drawing
the view into a `PdfDocument`, which gives the layout of the screen, not of print.

**To PetalBook.** `.Receive`, a second name of the one window, takes what the system's sheet sends (`ACTION_SEND` and `ACTION_SEND_MULTIPLE`, any type). The
interface saves what was received; `takesShared` in `app/build.gradle.kts` takes the app out of the sheets again, which a Core whose page does not would need.

- What arrives is copied at once, off the main thread, into `no_backup/shared`, which is in no backup. A card with "Cancel" shows when that takes more than half a
  second.
- Nothing another app says is believed: sizes are counted while reading, names are cleaned, addresses of files and of the app's own providers are refused. At most 20
  files, 100 MB each, 250 MB at once, 500 MB and 50 items of what the person can see, with 64 MB left free; a stream that says nothing for 30 seconds, or takes more than 10 minutes, is
  given up. A file is cut off if it is shorter than the opened file is said to be; the size that a provider lists beside the name is not looked at.
- The addresses in the clip count as files only where no file is named, and not beside a text that is sent as one: some browsers put the preview picture of a link there.
- A copy that is cut short by the end of the app is deleted at the next start, with one message. A failure that no window was there for is said by the next one.
- An item is taken once: not again after a turn of the phone, after the system ended the app, or from the recent apps.
- The page learns of it by `share.waiting`, reads the list with `share.list` and each file from `/device/share/{id}/{n}`, and deletes it with `share.done`.
- What arrived while somebody was signed in is that person's and hidden from others, also where the server did not take their credential at that moment. A session of the page's own
  counts as one person, until the server has said whose it is. Where somebody was there and it cannot be said who, the item stays hidden, until the same session is known by its person.
- A sign-out with `keep: false` and the deletion of the account delete what is theirs, also what is still being copied; what comes after the sign-out was asked for stays, for when they sign in again, but where only a session says whose it is; if the app is ended in the middle, the next start
  does it. Any other sign-out deletes nothing. What arrived while nobody was signed in goes to the next person who signs in.

## Other apps

A link to another site opens in the browser, and only after a press; in the same window `bridge.js` sends it there, before the web view tries it. The page itself can ask for it with
`link.openExternal`. A link to a file of the interface, or to what a phone does not have, leads nowhere.

## Before a release

- `data_extraction_rules.xml` needs a `<cross-platform-transfer>` (Android 16 QPR2, moving to an iPhone). While nothing is
  written there, everything may be taken along, the sign-in too. It asks for the identifiers of the iOS app.

## Not here yet

The official server, and with it [the way back from a provider](#over-another-site); passkeys,
downloads that go on without the app, updates of the interface.
