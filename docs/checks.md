# What was checked

[简体中文](checks.zh-CN.md)

On emulators with software drawing, with Core's sample data. Nothing was tried on a real phone. The bar as it is now, a capsule, was looked at with Core `66072cdc`, the commit in `core.json`:
[The capsule](#the-capsule). What is said of the bar everywhere else was seen before it had that shape. Tried with Core `14e8bf2a` and packages made with Gradle: the windows of all sizes, the bar with its page, back, once and twice at once, a tap while a page slides in, and the icon of the
downloads. With `8b79bdf2`: three backs at once, a page that is busy, back right after a page was opened, and the lists with the keyboard. The answers that are late, missing or `stayed` were tried with `845ceeb3`, which is the same in
both; the measures under [With the finger](#with-the-finger) and the rest with the commits before it.

## The build

`./gradlew testPlayDebugUnitTest testSiteDebugUnitTest lintPlayDebug lintSiteDebug lintPlayRelease lintSiteRelease assembleDebug bundlePlayRelease checkSiteReleaseUpdater`, and for the testers' build `lintPlayInternal assemblePlayInternal bundlePlayInternal`, with Gradle 9.9.4 and JDK 21 on Linux:

| What | Result |
|---|---|
| Unit tests | 718 for the build of Google Play and 756 for the one of the website, all passed; and 36 of the scripts in the page (`node --test tools/unit/*.test.mjs`) |
| Lint, debug, release and the testers' build | Nothing found. Set aside, each at its one place with the reason: views never made from a layout, calls whose feature was asked for before, a resource read by its name, scripts in the web view, back before Android 13, the long path of the drawn name, permissions that a release does not have. Three checks are off, which only say that something newer exists |
| Debug package | 68.3 MB (68,259,991 bytes), 52 MB of it the engine for two architectures, which lies in it uncompressed; signed with the key Gradle makes for the computer |
| Release bundle (AAB) | 7.9 MB (7,909,621 bytes), unsigned, 1.7 MB of it Google's part of the [notices](#notices-of-the-account); neither the engine nor anything of the test server is in it |
| Release for the website (APK), with a made-up address | 9.0 MB, unsigned |
| The testers' build | 38.4 MB to install by hand, 17.7 MB as a bundle, with the engine for arm64 |
| The wrapper | Its SHA-256 and that of Gradle are the ones gradle.org publishes |
| Another sum in the list for `webkit-1.18.0.aar`; `junit` missing in the list; another sum for Gradle | The build stops each time, and names the file |

Packages made with Gradle were looked at again on Android 17 (WebView 149) and Android 11 (WebView 147 and 140): home and
a document, both light and dark, and the keyboard; on Android 17 also the icon, turned, unfolded, a low window, density,
text size and language, and later back, with the finger and without. The rest below was seen before that, with the code compiled without Gradle and without the small
changes lint asked for.

## The capsule

With Core `66072cdc` and a debug package made with Gradle, on one emulator: Android 17 (API 37.2), WebView 149, 1080 px wide at 420 dpi, on a busy computer.
`tools/checks/capsule.mjs` for the second and third row, presses and pictures for the rest.

| What | Result |
|---|---|
| Home, light and dark, with gestures | The chosen entry begins 53 px from the left edge and the last ends 53 px from the right one. `insets.bottom` is 104: the system's 24 and 80 for the bar. The page does not move sideways |
| A language written from the right, also turned with the three buttons at 320 dp | The same place, with the entries the other way round |
| A press beside the capsule, three places | The page's |
| With the three-button bar | The capsule stands above the buttons, `insets.bottom` is 128 |
| Windows of 320 and 701 dp | At 320 dp all five names fit; at 701 dp the capsule is 480 dp wide and in the middle. `insets.bottom` is 104 and 112 |
| A window of 841 dp, a document | No bar; `insets.bottom` is the system's alone |
| Back from Notifications and from Me, by the key and by the finger | Home, with the app in front and Home chosen |
| Back at Home, by the key and by the finger | The app goes to the background, and is at Home when it is opened again |
| Back from the settings and from a note, by the finger | The page before |
| Android 11 with WebView 147, three-button bar | Home, light and dark, and the capsule going in and out over the lower edge as described. The rest is **not tested** there |
| WebView 140 to 146 and 148, a real phone, a screen with round corners | **Not tested** with the capsule; the place at round corners is held by `BarPlaceTest` alone |
| Films: a note opened and left by the key | Light: the capsule stays with its page, with that page's edge and shade; in single pictures it is one picture ahead. In one slide of three the emulator drew almost nothing. Dark: too few pictures between the first and the last to say more than that both ends are right |
| Films: the same by the finger, light | Exactly with the page, to the end |
| Films: the search opened by the bar, the keyboard up and down there and on Home | The capsule stands still; the keyboard goes over it and off it. The place never lies open once the keyboard is gone |

## On emulators

**Phone:** 411 × 914 dp. Android 17 (API 37.2) with WebView 149, unless another is named.

| What | Result |
|---|---|
| Home, dark, a document | The page fills the window. The page is told 24 px at the top and at the bottom; on home `insets.bottom` is 88 with the bar, 112 with the three-button bar |
| The bar: home and the notifications chosen, light, dark, with the three buttons, a low window, larger text, turned, unfolded, a dialog, the keyboard, a press, animations off (also on Android 11) | As described in [shell.md](shell.md#the-bar-at-the-bottom). Turned and unfolded there is none. In the back gesture the picture of the page before has the bar as it was, and nothing jumps when the page takes its place |
| Keyboard | The visual viewport goes from 914 to 578 px, the editing bar stands on the keyboard, `insets.bottom` is 0. Afterwards all is as before |
| The bar with its page: a note opened and left by the button and by the key, two backs at once, dark, animations off, two pages that both have it, the keyboard before it (also on Android 11) | It leaves and comes with its page, and stays between two that have it; with the animations off it is there or gone at once. In films looked through picture by picture its edge is at the page's: on Android 17 in 13 slides of 15, also on a busy computer, and in the other two one picture ahead or behind; on Android 11 in five of ten, and one or two pictures ahead in the others. The emulator draws three or four pictures of a slide. By the finger, also when given up, it is exactly with the page (Android 17). Not seen: a slide that is turned round halfway, for the page answered only after it |
| The same with the time and the curve of the page (400 ms, `cubic-bezier(0.4, 0, 0.2, 1)`) | **Not counted exactly:** the computer was too busy for it. The start was measured on Android 17 in 22 slides: in 17 within 1 ms of the page's, in two one picture early, in two one picture late, in one 120 ms late |
| The bar in the search (`tools/checks/search.mjs`), Android 17 and 11 | It stays where it is and 搜索 is marked, also with the keyboard over it, which it never stands above; `insets.bottom` is 0 then, and the room of the bar again as the keyboard goes. The same after turning with the keyboard open and back. Another entry pressed, a page found opened, and back: right. A focused field without a keyboard, as with one on the desk: the bar stays and the page keeps its room. What a screen reader is given has no bar while the keyboard covers it. A floating keyboard: in unit tests only |
| The settings, opened, a page of theirs, and back twice: by the key, by the finger, by their own button, Android 17 and 11 | Each step slides once. The bar goes over the lower edge while the settings slide in, as the page does not say that they do |
| The keyboard's motion, and the bar with it | [Below](#the-keyboards-motion) |
| Turned, unfolded (841 × 701 dp), a low window (411 × 381 dp), another density, larger text, another language, light and dark | The same page, activity and process each time. Text 1.5 times as large is so in the page too |
| A keyboard and a mouse plugged in and out (made up by the system's `uinput`) | The same page |
| What the page hears of a keyboard (`keyboard.hardware`), Android 17 (emulator, its own keyboard taken away) | `false` at the start, then one word for each keyboard plugged in or out (`uinput`), also while the app was away; the last word again after a reload. A device with volume and headset keys only says nothing. The same page and activity |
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
| A tap in the text while the page slides in | The keyboard comes and stays, seven times of seven on Android 17 and 11, 0.15 to 0.5 s after the press that opened the page, also while the page shows its placeholder |
| The icon of the downloads, as the first file is saved | It is there within half a second, at its whole width, and stays (also on Android 11) |
| The lists of tags and sources, with the keyboard | Five whole rows clear of it. With the phone on its side two: of 411 px the keyboard leaves 150, and the list has 74 of them |
| The icon as a circle, as a rounded square, themed, themed and dark | As drawn |

### In windows of all sizes

With `tools/checks/sizes.mjs`: a note of 25 paragraphs, the cursor in the middle of one, a word just typed. After each change the script looks whether
it is the same page, and at its width, the text, the cursor, the editing bar, the app's bar and the lines in view. No text was lost, no page loaded again, nothing covered a button, and the app
never ended by itself. The editing bar was where Core wants it: at the top from 768 × 600 px on, and in lower windows as wide while the keyboard is away; else above the keyboard.

| Android 17, WebView 149 | Result |
|---|---|
| Phone turned, with the keyboard and without | The same cursor and keyboard. On its side the keyboard leaves 150 px: two lines, eight without it |
| Phone in split screen, both halves, the line between them pulled: 411 × 304 to 411 × 599 px | Five lines and more without the keyboard. Android lifts the lower half when the keyboard comes there. **If the keyboard was up already as the split began, it does not,** and the lower half shows two lines, or lies wholly under the keyboard; closing the keyboard shows it again |
| Phone in a window of its own, 320 × 220 to 411 × 700 px | Three lines at the smallest, with the keyboard up |
| Unfolded and folded, 841 × 701 and 411 × 900 px: a note being written, home, a dialog open, a back held by the finger | The cursor and the keyboard stay, and so does the dialog; the app's bar is on home when folded alone. The back is given up, and the page stays. In a film, dark, no white or black picture; for some pictures the page still has its width from before |
| Tablet turned, 1280 × 800 and 800 × 1280 px | The sidebar at 1280, none at 800; the app's bar at neither. With the keyboard 9 lines on its side, 24 upright |
| Tablet in split screen, 417, 635 and 853 px wide | 8 to 10 lines with the keyboard |
| Tablet in a window of its own with Android's line of buttons above it, 320 × 172 to 800 × 652 px | The page begins below that line. With the keyboard six lines from 320 × 352 on, two at the smallest |
| Ended in the background, opened in another size | The note is there with what was typed |
| A keyboard and a mouse | Ctrl with Z, B, S and K reach the page, Escape closes the search, the wheel scrolls, the right button opens the system's menu for text, the mouse's back button goes back one step |

**Android 11, WebView 147, the phone alone:** turned, ended and opened in another size, and the upper half of a split screen (411 × 255 to 657 px): the same. The lower half was tried at one size, with the keyboard
up from before: two lines, and the cursor 19 px above what is in view until the next letter.

Not tried: a fold between two real screens (the emulator has one, whose size was changed along with the fold), Samsung's own windows, a real phone.

### The menu of New

With Core `9327da5c`, on Android 17 (WebView 149) and Android 11 (WebView 147), `tools/checks/menu.mjs`. The keys were sent over adb. No screen reader was used, only what the
system tells one.

| What | Result |
|---|---|
| Quick note: the first thing after a cold start, straight after signing in, and after the page was touched | The field has the cursor and the keyboard comes up by itself, every time: on Android 17 eighteen times of eighteen, on Android 11 ten of ten. Without the app's help it never came |
| Page | The new page opens, with the cursor in it and the keyboard, on Android 17 eight times of eight, on Android 11 three of three |
| Closed by a second press on New, a press beside it, back, back with the finger, Escape | The menu alone goes, the page and the app stay, and the next press opens it again. The page's own entry stays marked in the bar |
| Two presses at once | One menu, or none where it was open before the second; the next press opens it |
| Two presses, or New and then another entry, 0 to 0.3 s apart | No menu is left that does nothing: one that is open does what it says |
| Another page while it is open, and back | It does not come up again |
| The home screen, turned, another theme, another page, loaded again, asked again while it is open | It closes; one answer each, `null` |
| None, 21, two with one `id`, no list, no label, an entry that is not there | `denied`; the bar stays as it is |
| Asked on a page without a bar | `failed` |
| One that is disabled | Grey, a press does nothing and it stays open; the arrow keys pass over it, and the system names it as disabled |
| Two arrows and Enter | The choice is made |
| 20 with very long words | Two lines each with dots at the end, clear of the status bar and the bar, and it scrolls |
| Dark, text twice as large, a phone of 711 × 320 dp on its side; on Android 17 also right to left and animations off | Whole, over its entry. The keyboard comes as well |

### Signing in and out

Against PetalBook's own server on the same computer, with made-up accounts; its mail went to a file. Android 17 with WebView 149, and what is marked with
¹ also on Android 11 with WebView 147. How the session of a deleted account is cleared was tried in unit tests only.

| What | Result |
|---|---|
| A code by email; a password ¹ | Signed in |
| The session's cookie ¹ | `HttpOnly`, `Secure`, `SameSite=Lax`, for the one host; `document.cookie` is empty |
| The app ended (`kill -9`) as soon as the page shows that it is signed in, three times (on Android 11 twice) ¹ | Still signed in each time |
| A wrong password; too many attempts; no network at sign-in | The page says that it is wrong, and after three asks for the characters in an image; how many seconds to wait; that it is not connected. It works again once the network is back |
| Signing out ¹ | No cookie, an empty store but for unsent text, one entry in the history, the sign-in page |
| Signing out and cancelled at the web's question (the server took no text, and the page's store was full) | Still signed in, the same store, the text is there |
| The app ended 0, 0.15, 0.4, 0.9 and 2 s after the sign-out was done or on its way (on Android 11 all but 2 s) ¹ | All cleared at the next start, each time |
| Text kept on this device, and the app ended 0, 0.15 and 0.4 s after the shell had answered; then two starts without a network (`keptCut`, Android 17 alone) | Nothing of the person is shown, none of the server's answers is left, and the text is there. Before `Sweeping` the second start showed their space each time |
| Somebody signs out, with the text kept, without a word about it, and with nothing kept; another signs in at once, opens the app again and it is ended 12 s later; then two starts without a network (`nextAway`, Android 17 alone) | The new person's home each time, and no answer kept but theirs; the text of the one before is there unless it was given up. As long as each start cleared their `pb.signedIn` too, the first two said each time that PetalBook cannot be reached (the third was not tried then) |
| A service worker put there by hand, then a sign-out | It is gone. One that answers every address itself stays, and stands in for the interface as well |
| The same with an `answers.js` that says nothing | A mark that something is under way, then after 3 s the sign-in page. Ended 0.3 s later and started three times without a network: each time the page is there after the wait, nothing of the person is shown, and the text is there. Once somebody else has signed in it is not tried again |
| The answer to a sign-out lost, the server had not done it: the app ended at once; or left running for 26 s | Still signed in, nothing cleared |
| The same, the server had done it | Cleared, both ways |
| The same, and somebody else signs in at once ¹ | They stay signed in, and what the first left is cleared |
| Left for the home screen while signing out, ended by Android and opened again ¹ | The sign-in page, with nothing before it |
| The session ended from another device | The page says so, and nothing is cleared |
| Text of one account that the server refused, then signed out, and another account in the same space and on the same page | The second sees nothing of it and sends nothing. The first has it again after signing in, and it then reaches the server |
| A step to a provider; an answer that names another site for linking an account ¹ | The app's message; no browser opens |
| A fetch from another site, also by a redirect of the server; a picture at another port of the host, or without encryption ¹ | Refused |
| A picture from another site ¹ | Loaded without cookies. The request names the app (`X-Requested-With`), which the web view adds and the app cannot turn off |
| A picture that is redirected to another port of the host ¹ | **Loaded, and the session's cookie goes along** ([why](packaged-web.md#what-is-refused)) |
| The stream of events; an upload of 3 MB ¹ | Open; stored |

Not tried: a real provider or single sign-on; moving to another phone. In unit tests only, on no emulator: that nothing of the one before is seen on the sign-in page after the server has
ended a session, nor while it is not known who has signed in, and that the same person finds their downloads again.

### The app's own sign-in

Against the same server with its sign-in for apps, on Android 17 with WebView 149 and Chrome, and on Android 11 with WebView 147, whose only browser is a plain one without tabs of any kind (WebView Browser Tester). The same on both unless said otherwise.
The provider is made up (`tools/dev-server/provider.mjs`), and App Links were switched on by hand: Android's own check needs the key's fingerprint at the official server. The script is `appsignin.mjs`.

| What | Result |
|---|---|
| Updated in place from the version before, signed in, with a text that the server had not taken | Still signed in, the text is there. After the session was ended on the server and the person signed in again, the text reaches the server |
| A cookie of one person and the app's credential of another | The cookie's person goes on. Signing out ends both on the server |
| A provider, in an Auth Tab (on Android 11 in the plain browser); closed and tried again; Android takes the app's window away meanwhile | Signed in, also after another start; closed, the page is as before. Before `55b941a` a plain browser on Android 11 kept the way back for itself |
| The same in a Custom Tab of Chrome's, with a build that leaves the Auth Tab out (Android 17) | With a tap at the provider signed in. **Without one, as for somebody who is signed in there already, Chrome stays on the server's return page and the app waits** ([why](shell.md#over-another-site)) |
| A return with a wrong or no `state` while a sign-in is open, also a refusal; a return at another path or with another server as `iss` | Nothing changes. An open sign-in stays open, with the browser in front |
| With `f877758`, a return with no sign-in open and nobody signed in: the button on the server's return page, with the app ended before and with it running; an Auth Tab that was open when the app was ended (Android 17); a Custom Tab and the plain browser in the same case | The app comes to the front, in one window, and says for six seconds that this sign-in is no longer valid. The page is not loaded anew. Three more returns at once: still one message. After a start of the app the first seconds of the message pass while the page is still loading |
| The same with somebody signed in, with a text that was not sent; and with the app ended before | The app comes to the front without a message. Where it was running, the text and the page are as they were, and the server is not asked for a sign-in |
| Somebody signs in while the words are still there: the first person of a fresh app, then the same one again (Android 17; Android's setting for the time to act made the words stay for a minute) | The words are there with the password typed, and gone once the person is signed in, 12 to 17 s after they came. Before, only a sign-in of another person took them away |
| No browser on the phone | The page says that single sign-on did not work; a password does |
| A server without a sign-in for apps | The page's own session, as before. For a provider the app says that it does not support this way yet |
| The page's session gone while it is open; started without a network | Made anew under the page; "PetalBook cannot be reached", and signed in once the network is back |
| Ended before and after the server's answer to a renewal, and to the new session | Still signed in, all four times |
| Ended before and after the server's answer to the password, to the end of the sign-in, and to the new session | At the first two not signed in, and the next try works; at the last still signed in |
| Ended 0, 0.1, 0.3, 0.8 and 2 s after "Sign out" | At 0 s it had not begun on Android 17: signed in, with everything. Else, and on Android 11 each time, all cleared at the next start |
| Signed out without a network | Out and cleared at once; the server hears of the token once the network is back |
| Signed out on another device, then signed in again | The page says so; what is stored is there before and after |
| The same, then another person signs in, and the app is ended in the middle of it | The second sees nothing of the first: not in the page, the list of downloads or the app switcher. Until they are signed in, the list is kept |
| Text of one person that is not sent, kept at the web's question, and another person on the same page | The second sees and sends nothing. The first has it again, and it reaches the server |
| More devices in a day than the server allows (Android 17 only) | The page says that the limit is reached |
| The file with the credential damaged | The page goes on while its session holds; then the sign-in page. Nobody knows any more whose it was, so the next sign-in clears what is stored, but for unsent text |
| Signed out with that file damaged | Out at once; the page's session ends on the server. The device stays in the list there |
| Nothing can be written to the app's folder (it was made read-only) at a sign-in | "The sign-in could not be completed"; the server was never asked to complete it. Once there is room, the next try works |
| The same, only after the server has completed it | The same words. A minute later, still without room, the server is told to end that device |
| A temporary password, and more than ten minutes until there is a new one ¹ | The page asks for the password again, takes the new one and goes on signed in |
| The app's sign-in gone between its beginning and the password ² | The page begins once more by itself, and the person is signed in to the app |
| Android's keystore service stopped, then the app started | It starts, and the page says "This part could not be loaded. Try again", which does not name the reason. The page left open goes on by itself within half a minute of the service's return (seen on Android 11). Opened again with the service running, the person is signed in, before and after a restart of the phone. Before `9bf86f2` the app ended itself at the start |
| Signed out while the service is stopped | Out at once and for good; the server hears of the token once the service is back |
| A script of the page hands over bodies or sends the sign-in's requests itself | With no sign-in open the app takes none. With one open only the requests of the sign-in are carried, each body once; the app's own addresses are refused, and a secret made up by the page is not passed on |

¹ The refusal was made up by the server in the middle, once; what the page then asks is answered by the server itself. That the server refuses like that after ten minutes, and what it then takes, was seen without a phone.
² Made to happen by a script in the page.

**The log.** Every value that is a credential was collected by the server in the middle and looked for in all buffers of Android's log and in the app's own files.
No password, access token, refresh token, session or secret of a sign-in was in either, and the app itself wrote none of the lines below. The emulator is a `userdebug` build; whether a phone that is sold writes these lines was not seen.

| Line | Written by | The value then | What it is good for |
|---|---|---|---|
| The browser opens: `WindowManagerShell`, `WindowManager` (buffer `system`), once `TopTaskTracker`. The provider's address, with `state`, the attempt's number and the hash of PKCE | System UI, the system server, the launcher | **Still open**, for ten minutes at most | Not for getting into the person's account: the code is given out to the browser alone, and to exchange it takes the PKCE verifier and the secret of the sign-in, which only the app's memory has. Whoever reads it at that moment could sign in at the provider themselves and hand that return to the app: the person would then be in a stranger's account. PKCE does not stop this, as its hash is in the same address |
| A return through a Custom Tab: `TopTaskTracker`, `WindowManagerShell`, `WindowManager`. The address with `code` and `state` | The same as above | The first two **about half a second before the app uses the code**, the third at about that moment | Nothing by itself: to exchange the code takes the PKCE verifier and the secret of the sign-in. Accepted for the first version |
| A return is opened by hand: the same three and `adbd`. The address with `code` and `state` | The same, and adb, from the command of the check | Used: it was the check that sends a return a second time | Nothing. The server takes a code once, and the app a `state` once |
| A return through a Custom Tab after the app was ended: the same lines as for a Custom Tab | The same | Never used: it expires on the server | Nothing: the PKCE verifier and the secret of the sign-in went with the app's memory |

These are the lines of Android 17. With an Auth Tab a real return is not in the log, as the address does not travel as an intent. Android 11 shortens addresses in these lines: neither a `state` nor a `code` was in its log, also not with a return through the plain browser.
Another app cannot read these lines: Android shows each app only its own. adb can, and a bug report holds them; by the time somebody opens that, both values are used up or have expired.

### Files

The same server and accounts, Android 17 with WebView 149 and Android 11 with WebView 147, the same on both unless said otherwise. A small app of its own
(`tools/files-app`) was the only one to answer for files, so that what it gave was known. "Whole" is by SHA-256.

| Choosing | Result |
|---|---|
| A file of 200 kB and one of 100 MB, the size said, not said, and said wrongly (200 kB only) | Whole at the server. What had no right size was copied first; 100 MB took 5 s, with the upload |
| No name, no size; a file that takes 6 s to come | Whole; "Reading the file…" with "Cancel" |
| Three at once: `会议 记录 #1.pdf`, `b%20c.txt`, `😀.png` | Whole, with these names |
| Cancelled; an answer without a file; a file that breaks off, with its size said and not; one that ends early without a word, where only the opened file says its length; an app that never answers, or never gives a byte, then "Cancel" | The input gets nothing, and opens again |
| A name with `../` in it | Its last part alone |
| Another app names a file of ours, as `content:`, for another user, as `file:`; or a provider that does not exist | Not taken |
| Endings only (`.md`); one file; pictures | Every kind of file; one alone; the camera beside the files |
| A picture by the camera; left without one | Whole; nothing, and no empty file |
| Another app asks for the picture just taken, and for the app's settings by a path with `..` | Refused |

| Saving | Result |
|---|---|
| From the server: Chinese name, the same again, `../../up.txt`, `.hidden`, a mark that turns the text, 120 characters, no size, empty, 100 MB in 6 to 7 s | Whole each time; the second one is `… (1).pdf`; `up.txt`, `hidden`, without the mark, shortened with its ending |
| 36 files of one name | All there. The system numbers up to 32; from then on the app adds a number of its own |
| Ended while another app is in front | Said once the app is in front again |
| Made by the page: a table of 200 kB, one whose link is in no document, `data:` | Saved; the one in no document is called `download.csv` |
| The connection breaks, with and without a size; nothing more comes for 30 s; no network; 401; 404; a page instead of the file | Nothing is left, and the list says why |
| A redirect to another site, to another port, and within the server | Refused; nothing reached the other addresses |
| A link with `download` to another site or port, to a step of a sign-in, to a file of the interface | Not fetched |
| "Try again" after a break | Whole |
| Cancelled in the middle | Nothing is left, nor in the list |
| The app ended in the middle | The hidden part is gone after the next start, and the list says that it was stopped |
| The page loaded anew in the middle | It goes on, and is whole |
| 60 MB of room: a download and a chosen file of 200 MB | "No room", nothing is left |
| Opened, and shared, with another app | It gets the file whole. Taken away from Downloads meanwhile: a message |
| `share.send` with a text and an address, with an address; empty, `javascript:`, `content:` | Shared; refused |
| Signed out with one saved, one on its way and a copied file | The list, the one on its way and the copy are gone; the saved file is there |
| The session ended on the server; then somebody else signs in | The list stays; then it is empty |
| The message, the list and "Reading the file…", light and dark (dark on Android 17 only); on Android 17 also text at 200%, on its side, unfolded (841 × 701 dp) and with the edit bar | As drawn: nothing is cut off, and the bar, the edit bar and the system's bar stay free |

### Sharing

On emulators: Android 17 (image `android-37.2`, its own web view) and Android 11 with WebView 147, the same on both unless said otherwise. `tools/files-app` was the other
app (`.Send`). The tables from "To PetalBook" and "From PetalBook" are of the native part alone: Core's web had no part for what is received then, so the calls of the
bridge were made directly. "The box" is with the page that saves it, on Android 17 with a tall display cutout, against PetalBook's own server on the same computer.

| To PetalBook | Result |
|---|---|
| A title, a text and two files; then `share.done` | Listed once, the files whole at `/device/share/…`, a third one 404; deleted with the item |
| Our own provider, also with a user in the address; a file of ours as `file:`; a provider that does not exist | Not taken, nothing left, a message |
| A file that breaks off, or ends early | Not taken, nothing left |
| A size said wrongly or not at all, a name with `../`, no name | Whole, with a cleaned name |
| 101 MB; a stream without an end; 21 files (Android 17) | Refused, nothing left; 20 taken and one noted as too many |
| A file that does not come: "Cancel" (Android 17) | Nothing left |
| Turned, the theme changed, the app's process ended and opened again from the recent apps | Still one item |
| Back after sharing, with the app closed before and with it running | The app that shared |

| From PetalBook | Result |
|---|---|
| `share.open` with a title and an address | The system's sheet, without PetalBook in it |
| A file of a space; the export of one page as Markdown and HTML; a file that is not there (Android 17, signed in) | Shared whole; `gone` |
| The page shown as a PDF, 150 lines, the app dark, region US | US Letter, 4 pages, every line, black on white with white margins |
| A page of a space as a PDF, the app dark (Android 17) | Its print layout, light |

| The box, and saving | Result |
|---|---|
| Text with an address, shared while signed out; then signed in | The sign-in page says that it is kept; after the introduction the box opens; saved to the inbox as it was |
| A link with a title; a picture; three files; twenty files | A link with its title; the picture is shown small in the box; each file is one item of the drop area |
| A file of 105 MB; the same with a text | Refused with a message, nothing left; the box names it and keeps the text |
| "Not now", then from the row on Home | Nothing is lost; the box opens again and saves |
| The app ended after the item was taken; cold start by a share, the process ended, opened from the recent apps | Still one item |
| The app ended while the drop area had the file, or the server the page, and no answer had come | Looked up at the next start: exactly one copy |
| Offline (airplane mode), Save; then online | "Waiting for a connection"; sent by itself, once |
| Turned, and the theme changed | Not taken twice |
| Sign-out with two items waiting: keep; signed in again; sign-out: delete | Asked, and both named; hidden while signed out, there after the sign-in; then deleted with their journals |
| The box with a long text, with twenty files, and with the keyboard | Below the cutout (top edge at 394 px or lower, the cutout ends at 126), the buttons above the keyboard; light and dark |

Not tried on a device or emulator: A4, what another person sees (unit tests), the sessions of the page's own, a sign-out or an end of the app
while something is copied, the preview picture of a link (unit tests), a stream that stalls for 30 seconds (unit tests), the sheet with
the interface's own dialog, saving into a folder, the place without an account, Android 11 with the box, a phone of any maker.

### The build for testers

Android 11 with WebView 147. Without an address the build stops. Installed: "PetalBook 测试版", the icon with the band, version `0.1.0-test`; Android refuses `run-as`.
Against the server on the same computer, at an address with a port: signed in with a password, still so after the app was ended, a picture and a file of 100 MB saved.
**For this the package had the test authority added to it, and nothing else changed;** as it is built, it refused that server's certificate, as it should. It was not
tried with a server on the internet, nor uploaded to Google.

### The keyboard's motion

Core `5eed8d23`, on Android 17 with WebView 149 and Android 11 with WebView 147 and 140. In all of them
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

### The start of the app

Not tried on a real phone. With `tools/checks/start.mjs`: the icon is pressed in the launcher, the screen is filmed, and each picture of the film is looked at. Core
`9cc2cd64`, for the first two rows and the last three `5b9a039f` or `9f8cf88b`. Other work kept the computer busy at the same time, so times are far longer than on a
phone, and what was timed is not given as a measure. A build with log lines said what took the mark away.

Android 17, WebView 149:

| What | Result |
|---|---|
| Cold, five times | Launcher, the red ground, the bud, the leaves, the mark at rest. No picture of another colour between. The motion begins after the system has handed its own screen over, each time |
| Dark, twice | The same red. The films end while the mark still stands |
| A page that takes 2.5 s for each answer | The mark stands until the page is there, then fades over it |
| A server that never answers | The mark leaves by `app.shown`, over the words that it takes long and a button. Then the page that says the app cannot be reached, with nothing blank before it |
| The system's animations off | The whole mark from its first picture on, then the fade |
| Back from the background | The page as it was, no mark |
| The page's process ends once | The mark stays, the page is loaded again, says `app.shown`, and the mark leaves by it. Tried with 60 s in place of the ten, as the emulator needs longer than that for loading twice |
| It ends twice | The page that says it could not be loaded, and the mark gives way to it |
| The window is made anew in the middle | The mark stands in the new one at rest, and leaves by the new page's `app.shown` |
| No camera cutout and six shapes of one, upright and on the side | The ground to every edge, the mark in the middle. In 2 of 14 pictures the emulator had not turned as asked, so *none* on its side and *tall* upright are missing |
| A fold: started folded and open; opened and folded while the mark stands | The ground to every edge and the mark, 96 × 108 dp, in the middle of the window each time; the motion begins once for each start. The steps between the two sizes were not filmed |
| A tablet, both ways up; windows of 320 × 220 and 411 × 700 dp on it | The same. The smaller one was asked for as 200 × 200 |
| A question of the system over the mark | None can come: the app asks Android for no permission |
| Pressed three times while the mark stands, on the page and on the bar | The page hears nothing. In the same places afterwards it hears all three |
| Back while the mark stands | Leaves the app |
| A question of the page; a WebView that is too old; signed out | The mark still stands under the question; it gives way to the page that asks for an update; it fades over the page for signing in |

Started by `adb`, by an intent of another app and from the list of recent apps after the process had ended, the system showed a screen of its own
on Android 17 as well, and handed it over: the same as from the launcher. A start without one was not found, so it was made up, one film each: a build that is not told
of the system's screen sets out 0.3 s after its first picture, and one that hears of no picture either sets out by the 1.5 s; both from the beginning, with the bud.

Android 17 with the sign-in for apps in it: cold and by each of those ways, signed in, and cold signed out: the same as above. Four cold starts each in turns with a build
that has no mark, at a load of 4 to 6: the web view is there after 2.4 s instead of 1.6, later in each pair, by 0.7 to 1.1 s, as it waits for the motion's first
picture. When the page says `app.shown` varied by more than that: in two pairs it was sooner with the mark, in two later.

Android 11, WebView 147. The first four rows with the order that is in the app now, the others with the one before it, in which only the motion began earlier:

| What | Result |
|---|---|
| Cold, light and dark | Launcher, the red ground, the bud, the leaves, the mark at rest, the page. No picture of another colour between |
| Started by `adb`, by an intent of another app, from the recent apps after the process had ended | The same |
| Signed out | It fades over the page for signing in |
| The system's animations off | The whole mark at once, then the fade |
| No network; a server that never answers | The page that says the app cannot be reached; for the silent server the mark leaves after ten seconds, over what the page has until then |
| Back, and three presses while the mark stands | As on Android 17 |
| The page's process ends once and twice | As on Android 17 |

**Left and opened again,** both versions of Android: left once the start is over, the page is there and no mark; left while the mark stands, or as soon as
it has gone, the mark at rest or the page. Leaving in the middle of the fade itself was not hit. Two things are seen for a moment on coming back, and `main` before this
change (`905e52f`) has both. One film of each build; to see it: open the app, wait for the page, go to the home screen, press the icon.

| | This | `main` |
|---|---|---|
| Android 11: under the system's own picture of the app, which fades, the page's place is empty; the bar is there | about 0.35 s | about 0.35 s |
| Android 17: the bar fades and is there again, the page goes on under it | gone for about 0.5 s | about 0.7 s |

**On Android 11 the page comes first, and the motion later.** The system fades its own screen out after the window's first picture and does not say so.
At first the motion began at once, and nobody saw the bud grow: the mark only faded in, almost finished. There are two ways to put that right: page and motion
both wait for 300 ms, or the page is made at once and the motion waits. Making the page holds the main thread, so in the second way the motion sets
out only when that is over, and the ground stands empty for longer. Cold starts in turns on an emulator with other work on the computer, medians in ms, from
the system's own entry of the start (the mark first seen: in the film, from the press):

| | Before | Both wait | Page first |
|---|---|---|---|
| **6 starts each,** load of the computer | 5.8 | 5.6 | 4.9 |
| The page begins, after the first picture | 668 | 1184 | 708 |
| The mark is first seen | 1030, almost finished | 1447 | 1730 |
| The mark is gone | 6979 | 7424 | 7401 |
| **8 starts each,** without a pause that only the debug build has: load | 11.4 | | 10.4 |
| The page begins, after the first picture | 911 | | 832 |
| The mark is first seen | 1382, almost finished | | 2509 |
| Longest gap between two pictures of the motion | 64, in 2 or 3 pictures | | 110, in 6 |
| The mark is gone | 10486 | | 10771 |
| **4 starts each,** the same, less other work: load | 5.1 | | 5.1 |
| The page begins, after the first picture | 638 | | 644 |
| The mark is first seen | 1059, finished | | 2093 |
| The mark is gone | 7994 | | 8685 |

In the first 14 pairs *page first* was slower than *before* 7 times and quicker 7 times, by 16 ms in the median; in the last four it was slower 3 times,
by 0.6 s in the median. Over all 18 that is about 0.1 s. Single pairs differ by seconds, and four are few, so whether it costs time is open. The app has *page first*. On a phone all of this is far shorter, but how much was not measured: should the ground stand empty for too long there, the
other way is the one to take (`StartScreen.waitForTheSystem`: `tell` only with the motion).

In two films of an earlier build, in which the mark set out while the system's screen was still there, a black strip as high as the status
bar was seen for a moment. It was in none of 24 films after that was put right, and its cause is not known.

**Not proven:** how smooth the motion is and what it costs in time on a phone, how much later the page comes there than without it; a screen reader itself (its shapes are not among what the system lists for one, the page below is).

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
| Two and three backs at once, by swipes, keys and both | One step for each; none leaves the app while the picture lies there. In some runs the system itself made no back of the second swipe; its log says so |
| Back within a second of a tap that opened a page | Nothing goes with the finger, the page slides out by itself, and nothing blank is seen. Later it goes with the finger. A finger that is down before the page has opened anything on home leaves the app |
| `nav.back.gone` | Once, after the picture has faded: 0.15 to 0.25 s after the last answer here. It has the number of the back whose picture that was, also where later backs were answered with it. Not after a gesture that was given up. For a menu it comes with `nav.back`, as the app never laid a picture over it. Home pressed under the picture: when the app is in front again |
| A page that never answers | The picture goes after 4 s, also with a second back after 3 s: that gives it no more time |
| Two backs, the first `arrived`, the second `stayed` or `asking` | The picture goes and shows the page that was come to |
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
or fast anything is on a phone, a screen reader.

**Why not WebView 139:** the one tried here (139.0.7258.0) draws no list markers: no bullets, no numbers, no text given as
`list-style-type`, nor the triangle of `<details>`. It is so on a bare page too, and in Android's own app for testing
WebViews. 140.0.7339.0 and 147 draw them all. So the app asks for 140.

**Known in Core:** when the window's width or the density changes, the place in the text moves a little. That is Core's, and is
being repaired there.

### The colors of the palette

With Core `66072cdc`. The first rows are what the unit tests hold; the later ones were seen on one emulator, Android 17 (API 37.2) with WebView 149, on a busy
computer, by `tools/checks/palette.mjs` and in single pictures. "Two others" are the first two palettes the settings offered beside the default.

| What | Result |
|---|---|
| The message: a form missing or one too many, a form that is no set of colors, each of the ten names missing, one name too many, 28 ways to write a color wrongly, large letters among them, in each of the twenty places (`PaletteTest`, `CallTest`) | `denied`, and nothing is taken |
| The default palette against what the app had written in it (`PaletteTest`) | The same in 16 of 20 places. The four: the quieter text beside the bar is the bar's own (`#6b6b6b` for `#737373`, `#a3a3a3` for `#a1a1a1`), a filled button's text in the light form is `#fafafa` for `#ffffff`, and the dark petal color is `#ef86a0` for `#ee86a0` |
| What was kept, read at a start; nothing kept, or something that is not whole (`PaletteTest`, `LookTest`) | The colors as they were said; else the default |
| Light or dark by `theme.set` and the system (`LookTest`) | The form that was chosen; with `system` the system's |
| A change: its time, the way of each color, from light to dark, turned round halfway, the system's animations off (`LookTest`) | 200 ms, `ease-out`, every color between the two from the first picture to the last; from where it is; at once |
| Names, icons and the count on the bar in the default palette (`BottomBarTest`) | At least 4.5:1, and 3:1 for the count's ground. Other palettes are Core's to hold (`appColors.test.ts`), by pairs of its own |
| Unit tests in all | 486, all passed. What is kept is written and read by Android (`KeptLook`), which no unit test reaches |
| The default palette and two others, light and dark, pressed in the settings | The twenty colors that the page says are kept, and the page and the edges have them |
| Home with each of them, light and dark | Capsule, chosen entry, count and the ground behind have the palette's colors, the icons of the status bar can be read |
| The app stopped and started again with another palette than the default | The start is magenta as ever; then the page and the bar are in the palette, without a choice being made again |
| The system from light to dark and back, and the system's animations off | Changed back, the page and what is kept are as before; with the animations off the colors are accepted. What is seen in between is in the films alone, see below |
| Seven wrong messages, light and dark | `denied` each time, and what is kept is the same as before |
| Films of a change, light and dark | **The bar and the page do not change in the same picture here.** The bar goes over at once, in some 200 ms; the page is seen in its new colors 0.6 to 1.3 s later when the system changes. The page's own browser takes 160 to 570 ms from its call to its first new picture, and then the emulator draws slowly. How far apart they are on a phone is not known |
| Films of four starts, two light and two dark | Nothing flashes as the start screen leaves: from the brand's ground straight to the page with its bar. In one very slow start there was no picture in between |
| WebView 140 to 148 except 147, a real phone | **Not tested** |
| After a sign-out, and with somebody else signed in | **Not tested** |

### What the app moves itself

Films of `screenrecord`, looked through picture by picture, on two emulators: Android 17 with WebView 149, and Android 11 with WebView 147 and the three-button bar. The computer was busy and the drawing is
software, so a motion has between 3 and 25 pictures and the times are rough. That the times and curves are those of Core's table is held by `MotionTest` and `MotionUseTest`.

| What | Seen |
|---|---|
| The message of a download | Android 17: rises and fades in, goes by itself; a second one takes its place |
| The list of downloads | Both: comes up from the lower edge and goes back there; rows that are cleared or come open and close their room. As its window gets another height, a single picture can show it a little off its place. The three buttons can be read on it, light and dark |
| New's menu | Both: grows out of the entry and fades in, draws back and fades out. Back closes it. Two backs in one go close it and then leave the app: three times of three on Android 11, three of five on Android 17; in the other two the app stayed at Home |
| The bar over the window's lower edge | Both: in and out, with its shadow |
| Back under the finger, gone through with and given up | Android 17: the page before lies aside and darker, and the page goes on or comes back |
| The ground of the chosen entry | Android 17: one fades out while the other fades in |
| A page that cannot be loaded | Both: "Try again" shows that it is under way, and the notice fades once the page has a picture. That first picture can still be empty, and the content follows |
| Light and dark | Both: the bar goes over in some 200 ms, before the page, as said above |
| The same with the system's animations off | Android 17: the list, the menu, the bar over the lower edge and the colors are there or gone at once. The film of the message began too late: **not tested** |
| A sign-out while the message, the list or the menu is open | In unit tests only (`OfPersonTest`, `MotionUseTest`); **not tested** on a device |
| A real phone | **Not tested** |

## The app updates itself

`tools/checks/updates.mjs`, on emulators, with debug builds of `site` (`versionCode` 2, 3 and 4), a list on this computer and a key made for it ([updates.md](updates.md)), and Core's sample data. What Core's page shows was looked at with a
copy of Core in which one condition was taken out, as it shows updates on a computer only.

| Tried | Android 17, WebView 149 | Android 11, WebView 147 |
|---|---|---|
| The version is found, fetched and ready; restart; Android's permission is given; installed | Without a further question. The app comes back by itself within a few seconds, on the page where it was | Android ends the app as the permission is given; the window comes back, and Android asks once more. After "Install" the person is **on the home screen**: Android 11 does not let the app open itself. Opened by hand it is on the page where it was |
| The next version | No question at all | Not tried |
| Text written a moment before the restart, with the server cut off | There, and still to be sent. The sign-in too | The same |
| Back instead of the permission; "Cancel" at Android's question | The page as it was, the text there, the version still ready | The same |
| The app ended (`kill -9`) after 20 of 63 MB | Goes on from there at the next look (`Range`) | |
| One byte of the package changed, by a list that names the changed one | Android cannot read it: refused, deleted, and not fetched again | |
| A package signed by somebody else, in a list that is signed rightly | Refused, deleted, not fetched again | |
| One letter of the list changed | Refused, nothing fetched | |
| The package that is ready changed on the disk | "The update did not pass verification and was not installed." | |
| A metered network | Told, nothing fetched. `update.store` then fetches it and offers "Install" | |

Tried later, with Core `f39329ea` as it is, which shows updates on a phone too. The emulators were slow: Android 17 had the package after about 10 seconds.

| Tried | Android 17, WebView 149 | Android 11, WebView 147 |
|---|---|---|
| Text typed, restart, and Back after 0 to 9 seconds (`back=<ms>`) | At 0, 0.2, 0.5, 0.9, 1.3, 1.7, 2.2, 3, 4.5, 5.5, 6 and 7 seconds: back at the page. 14 seconds later the same process runs, the text is there and the version is still ready. At 6.5, 7.5 and 8.5 seconds: installed, Back did nothing | At 0, 0.5, 1.5, 2.5, 4, 6 and 9 seconds: back at the page, the same |
| The home screen during the installation (`home=<ms>`) | Installed without a question, while the app was in the background | Nothing appears over the home screen. Back through the recent apps, Android's question is there; by the app's icon (`,icon`) the page is, and the version is still ready |
| The dot at "Me" with a version ready, light and dark | There, on "Me" and elsewhere; TalkBack's name is "Me, a new version is ready" | The same |

In unit tests only: an unsigned list, one of the desktop or of the other channel, one with an older or too large number, redirects, a package longer or shorter than the list says, a full disk, a network that becomes metered, three failed installations.

The builds: the one for Google Play stops when a permission of the updater is put into its manifest. A release for the website stops without an address, a bundle of it always, and a trial address that is not of this computer or not https stops every build.

**Not tested:** a real phone; Android 12 to 16; a real server and a real key; a release of `site` installed and updated; Google Play Protect's opinion of the package; a phone that has the app from Google Play and then this one; a disk that is really full; downloads still under way at the restart; the app's own words in Chinese on the screen; the check of a real attestation before signing (`gh` was a stand-in).

## The engine

With Core `66072cdc`, a debug package made with Gradle, and PetalBook's own server with made-up data: 60 pages, one of them 560 KB in the engine's answer, and an attachment of 700,000 bytes.
Android 17 (API 37.2), WebView 149; the rows marked with * also on Android 11, WebView 147. `tools/checks/engine.mjs`. Core's interface showed nothing of an engine that did not write, so the calls were made in the page by their names.

| What | Result |
|---|---|
| A space kept * | There after 0.3 to 0.5 s; `copies.list` says `ok`, and `copies.changed` came twice |
| The page's requests to `/device/api` * | The large page whole, in 26 to 53 ms at the start and up to 240 ms for the first; 30 at once, all whole |
| An attachment, whole and in part * | The right bytes. **The web view skips to the beginning of a part by itself,** also in an answer that is only the part: without `Engine.Part` nothing or an error came |
| Refused * | A write 403; a frame shows nothing; other addresses below `/device` 404. Before there was [writing](#writing) |
| The network cut, the app ended and started * | Home and a page that was open before are there, the page as "the version from … on this device": from the interface's own store. The engine answers for every page of the space, and says `offline`. With the network back it goes on |
| The same within 30 s of a sign-out before | The engine answers. The interface said that PetalBook cannot be reached, as each start still cleared its store then; now the word of who is signed in stays, and home is there ([signing out](shell.md#signing-out), seen with `nextAway`) |
| The app left for 12 s, and back * | Nothing asked of the server meanwhile, `copies.set` refused; asked once on the return |
| Mobile data instead of Wi-Fi, then a space kept * | It stays `making`, and is there 5 s after Wi-Fi is back |
| Signed out * | No file in `no_backup/engine`, nobody remembered, none of the pages' text in the app's files outside the web view's folder; `/device/api` 404 |
| Signed out without a network; and while the server does not answer the copy's request | The same. The second took 0.1 s |
| Ended 0, 40, 150 and 400 ms after a sign-out was asked for | The same after the next start |
| Ended 1.2 s after it, while the server did not answer the engine | The same, on Android 17 alone. Before the request was on the disk first, the app opened signed in, without the copies |
| A kept space deleted on the server, then a sign-out with `changes: 'send'`, with a network and without | `unsent` both times, and all is as it was: the copy is read, `copies.list` says `readonly` with 0 unsent. With `discard` nothing is left. Android 17 alone |
| Another person after a sign-out | No space, 404 for hers, no text of hers |
| The server ends her sign-in | The copy stays on the disk and is not given to the page. Another person signs in: it is gone |
| The log, all of it, and the app's own files after a sign-in, a copy and a pause | None of the tokens, sessions and codes that had passed. The web view's folder was not looked at |
| [Go's memory setting](#gos-memory-setting), once with and once without, after 180 answers of 560 KB | Marked memory (`LazyFree`) 0 MB with it, up to 12 MB without; `RssAnon` 141 and 147 MB for the whole app |

**Not tested:** a real phone, arm64 at run time, pages of 16 KB, a network that asks for a sign-in, a proxy, a change between two networks while a copy is made, a large space in the app, and Android's freezing of the app, of which the emulator showed nothing.
The step in the workflow that builds the engine has not run yet.

### Writing

With Core `71c8d8c6`, a debug package, and PetalBook's own server with made-up data. Android 17 (API 37.2), WebView 149, on an emulator. `tools/checks/writes.mjs`. Most writes were made in the page by the call's name, as the interface makes them; `typed` is by the keyboard.

| What | Result |
|---|---|
| Typed in the editor without a network, the app ended, the network back | The text is on the server. 6 s after typing, the interface had left it with the engine as something unsent, and not yet in the page |
| Changed, made, moved and deleted without a network, the app ended | All is there after the start, and each is once on the server |
| Ended 44 times, 25 to 2,860 ms after a save of 2.1 MB was asked for | Always the old text or the new one, whole. All 9 saves that had been answered were there |
| The process stopped (`SIGSTOP`) for 6 s, 30 to 400 ms after a save of 2 MB was asked for | All five were answered after it, and are whole |
| One line changed on the device and on the server | Two pages, with one text each |
| A page of 5.06 MB with letters outside ASCII | Answered after 3.0 to 4.3 s; carrying 5 MB to the engine alone takes 0.18 s. The app then held 200 to 241 MB in all. The same on the server |
| No room on the device | The save is answered with 500 (`internal`), the page is as it was; a sign-out is `unsent`, one with files `failed`. With room again it is saved and sent |
| Signed out without a network with something unsent | `unsent`, with `changes: 'send'` and without a choice. With the network back it is sent once, and no copy is left |
| `copies.export`, closed and then saved | `canceled`, then the archive with the page; it is still unsent |
| A sign-out with `changes: 'export'`, closed and then saved | `canceled`, the copy as it was, no file. Then the archive with the page, and no copy is left. A page made while the system's window is there is refused (`failed`) |
| A sign-out with `changes: 'discard'` | No copy is left, and the server has nothing of it |
| The app ended while the system's window for the files is there, then Save pressed in it | No archive is left, not an empty one either. After the start: signed in, and the text is there |
| The app's window taken away under the system's (`always_finish_activities`), then Save pressed (`remade`) | The new window goes to the sign-in, no copy is left, and what the page had stored is gone. What is stored after the next sign-in is still there after a new start. In the first version the new window went on showing the person's space, and nothing was cleared |
| Files left from an earlier sign-out, put there by hand | The app offers them after its start, again after the window was closed, and no more once they were saved. The first version did not offer them after a start |
| Ended 0 to 100 ms after a sign-out was asked for, with something unsent | Signed in, and the text is there. The note of the sign-out was on the disk in none of these, so it was put there by hand too: dropped with something unsent, and brought to its end with nothing |
| A damaged database | `unsent` with `send` and `export`, and nothing is deleted; with `discard` no copy is left |
| Refused | `engine.request` with `GET`, another address or 17 MB: `denied`. A write by `fetch`: 405. A page of 9 MB: 413, from the engine. The page's own call is not in a frame |
| The day in Kiritimati (UTC+14) and Pago Pago (UTC−11) | A page without a title has the device's day in its name and in `created`. Only in Kiritimati was that another day than in UTC |
| The server's list of copies | After a sign-out with a network the copy is gone. After one without, it was still listed 15 s after the network was back |

**A sign-out that deletes only what was shown.** With Core `617cd80f`, on Android 17 with WebView 149, the same server and script; the rows above with `discard` and the damaged database are of the Core before it. The first two rows are with Core `a72ba541`, the commit in `core.json`; the first was seen with both.

| What | Result |
|---|---|
| A page not sent, no network, "Sign out", and another page made while the question is there; then "Delete" (`shown`, pressed in the interface) | Nothing is deleted. The question comes again with "The list has changed", and its list has both pages. "Delete" again: the sign-in, no copy is left, and the server has neither. The button that closes the question is there each time |
| The question closed with its button, once as it is asked and once as it says "The list has changed" (pressed by a script that is not kept) | Still signed in, both pages are there and nothing is noted, also after the app was started anew. With the network both are sent |
| `changes: 'discard'` before anything was shown, and after it | `unsent`, and all is there; then no copy is left |
| A damaged database | `unsent` with `send`, `export` and `discard`, and nothing is deleted; with `everything: true` no copy is left |
| The same in the interface (`unknown`) | The question, then "Delete the data on this device and sign out?", then the sign-in |
| A space deleted on the server with something unsent in it (`gone`) | One question, then the sign-in, and no copy is left. Its list was not unfolded |
| The app ended after "delete", its note put there by hand (`asked`) | Not as shown: dropped, signed in, the text is there. As shown: brought to its end before a page is open. Both also with three windows opened one after the other, the first asking and the last staying; the refusal once more with a build in which the engine took six seconds |

**Not tested here:** what another app shares while a sign-out goes on (only in `SharedBoxTest` and `SigningOutTest`), and an engine that does not answer (only in `EngineKeeperTest`).

**Not tested:** a real phone, Android 11, saving to a cloud service, the app ended while the archive is written, a full disk while an archive is written, storage that fails as an archive is written through to it, a keystore that does not answer at a sign-out (only in `EngineKeeperTest`), and Android's own freezing of an app.

### An update of the app

The debug package of `490c1c9`, with Core `1fb3f5d6`, and over it that with Core `4dae2b3a`. Android 17 (API 37.2), WebView 149, on an emulator and a busy computer, with PetalBook's own server and made-up data. The rows of a later version are with Core `f42bf472`, the commit in `core.json`. `tools/checks/upgrade.mjs`; the writes and the calls were made in the page by their names. For the later version the number in both `local.db` was made one larger by hand.

| What | Result |
|---|---|
| Three pages made and one changed without a network, and two pages of this device; the new package installed over the old one, still without a network | `local.db` is converted from 6 to 7 in both places. All six pages have their text, and four changes are unsent |
| The network back | All four are on the server with their text, and nothing is unsent |
| A later version, with something unsent: the app started | The message, over home. Closed, it does not come back with the app from the home screen. Whoever was signed in still is, and the server's pages are there |
| Then `places.open` of the pages of this device | `newer`, and the page stays. The app shows no message of its own; the page has the words |
| Started where the pages of this device were seen last | The account's place, with the message, and it is the place that is noted from then on |
| `account.signOut` without `changes`, with `send`, `export` and `discard`, and with `discard` and `everything: true` | `newer` each time, and whoever is signed in still is |
| Then with `changes: 'leave'` | The sign-in is over, and all files stay |
| The files of both places, by their sums, after each of these rows | The same bytes. Only an empty log beside a database, of no bytes, was gone |
| The number put back, as if the app was updated | All is there. After signing in again, what was unsent is sent, once |

`update.store`, called on the same emulator, whose store is only a stub: the browser came up for the page of Google Play.

**Not tested:** `update.store` with a store that works, the answer 426 from a server (only in the unit tests), a sign-in at a provider with the window made anew meanwhile, a real phone, Android 11, the message in Chinese on the screen, a package whose Core has a later version of its own, a full disk during the update, and the app ended while it converts.

### Without an account

With three branches of Core merged for the trial, `5737117c` and what came after it: the engine for the pages of this device, and the interface's part of them. A debug package, and PetalBook's own server with made-up data.
Android 17 (API 37.2), WebView 149, on an emulator and a busy computer; the rows marked with * also on Android 11, WebView 147. The pages were opened with the interface's buttons in the first row, the export and the sign-in; elsewhere mostly with the call's name.

| What | Result |
|---|---|
| First start without a network, nobody signed in * | The sign-in page says that it is offline, and offers to use the app on this device without an account. The step after it opens the pages of this device |
| A line typed, the app ended 1.5 s later and started, all without a network * | In the place shown last, and the line is there. On Android 11 the page was made by the call, not typed |
| The app left after that | The line is in the page's own file |
| "Sign In…" in Me, and back with "Open Pages on This Device" | Each place has its own `localStorage` and cookies; nothing of one was in the other. The other place is where it was, at its page and with its history. One press, 2.5 s after a start, did nothing; the start was probably still over the page, which takes no touch then. Three more were taken |
| Asked for in the pages of this device | `/api/…` and `/device/local/api/…` 404; `account.signIn`, `account.signOut` and `copies.list` `unsupported`; `places.open` with `//…` or an unknown id `denied` |
| Asked for by an account's page | `/device/local/api/spaces` has the pages of this device; a write there is `denied`, but for the note of what was copied, which reaches the engine |
| A page written in the account without a network, then the other place opened, then the network back | It is on the server while the pages of this device are shown |
| The account signed out | No file of its engine is left. The pages of this device, their storage, cookie and list of downloads are as they were |
| A page exported as Markdown without a network | In Downloads, with the page's text |
| From one place to the other, filmed: dark, and with one light and one dark | The picture before stands until the other page is there, then fades. No picture is white in the dark one, and between light and dark the brightness goes one way only |
| The system's backup, with Android's own test transport: as to the cloud, as to a new phone * | `local.db` and the spaces; `kept` only to a new phone; never `state`, a file beside `pages`, or anything of the account |
| Without encryption by the phone * | Nothing is taken |
| Installed again, and restored | "Open Pages on This Device" at the start, the page is there, and was changed when it had been. Before `PagesBackup` it was of January 1970 |

The test transport cannot say that the phone encrypts, and on Android 11 not that it is a move. Those conditions were taken away for the trial, to see what the rest of the rules lets through. **On this slow emulator the sign-in page
once gave way to "PetalBook cannot be reached":** the interface waits 2 s for `places.list`, and the answer took up to 7 s while the start was drawn. For all rows but the first look the interface's limit was raised in the package.

**Not tested:** a real phone, WebView 140, a device whose web view has no second storage, Google's own backup and move to a new phone, a folder of more than 25 MB, an export of a whole space, a full disk, and the app ended in the moment of a change of place.

### Reminders

The debug package with Core `82cda07d`, `6344266c` and `a7b1029c` merged for the trial, on the emulators of the section before. The interface has no to-dos with a time yet: the lists were handed over by the call. Rows marked with * also on Android 11.

| What | Result |
|---|---|
| A list without `ask`, notices never allowed | No question; `unasked` |
| With `ask` | Android's question. Wiped away with back: `unasked`, and no `ask` brings it again. "Don't allow": `off`, and it does not come again. "Allow": `on` |
| "Alarms & reminders" allowed on Android's page, the app awake | `exact`, 0.2 s after its time. On Android 11 it is so from the start, and `reminders.settings` for it is `denied` |
| Not allowed | Two alarms; a reminder set 20 s ahead came within 40 s. While the phone slept (Doze, forced) one set 30 s ahead came 23 s late; with the permission 0.03 s |
| The permission taken back while a reminder waited | Android ended the app and dropped the exact alarm. The second one brought it 30 s late, of 40 s ahead. Allowed again: exact again, without the app being opened |
| Tapped with the app in front, and from the home screen * | One `nav.open`, and the same document as before |
| Tapped with the app ended * | The app opens at the to-do's page, in its place |
| Tapped from the other place, both ways | The other place opens at that page |
| The phone started again * | What was missed is there, and the next comes, without the app being opened |
| The app updated; the time zone changed with the app ended | It comes at its time |
| The clock set on by 11 minutes, and back | What became due is shown, once |
| "Force stop" | No alarm is left; the reminder is there once the app is opened |
| `account.signOut` | The account's list, its notice and its alarm are gone; those of this device are there. Tried with nobody signed in |
| Notices allowed again after some came due | Those do not come; the next ones do |
| The phone's language changed, the app not opened | The channel has the new name |
| A locked screen that hides what is private | The public sentence, without the title. It said "Reminder" then, and says "To-do reminder" now |

**Not tested:** a real phone, and what makers add to save battery; a whole night in Doze; Android 12 to 16; more than two reminders at once.

### Notices of the account

`tools/checks/push.mjs`, on Android 17 (API 37.2), with the interface and the engine of Core `928e9857`, PetalBook's own server with made-up data, and no Google: the debug package had a made-up address, the proxy in front of the server answered `/api/app/push`
and kept what it got, and the messages were sealed on the computer for the key that the app had sent. The last three rows are of other packages, as they say.

| What | Result |
|---|---|
| A fresh install, at the sign-in page; then signed in, the tour over the home page | No question. It comes once the tour is closed, over the home page |
| "Allow" there | The server has the address and the keys |
| Wiped away with back; then a cold start, a to-do time set (`ask`), an update of the app, a second person signing in | No question again; `unasked` |
| `push.enable` after that | The question |
| `push.enable`, "Allow" | One question. `on`; the address, the key (65 bytes) and the secret (16 bytes) are with the server |
| A message with the account's page in front | No notice; the page got `notices.changed` |
| The same with the pages of this device in front ² | The notice is shown |
| An address that is said again each time it is asked for, as Google's library does ² | Asked for once in 150 s after a start, and the server told once |
| All five groups with the app closed | Who and what, in the channel of the group; two of one space in one stack |
| A message that nobody can open; one whose details are of another notice | The sentence of the group |
| Locked, as the phone is at first | **The contents show.** Android gives each channel `lockscreenVisibility` "no override", whatever the app has said |
| Locked, where the person hides what is private | The sentence alone; the contents once it is unlocked |
| Read on another device; `notices.keep` with nothing unread | Those notices go, the others stay; all go |
| Tapped with the app in the background, and with it ended | `/notifications/{id}`: one `nav.open`; the app opens there. Another app that starts `.FromNotice` is refused |
| A message with the app ended | The notice comes, without a window |
| A to-do that the phone has said already, from the server too | One notice |
| A sign-out without a network | The notices and the keys are gone, with the network still off; what comes after is not shown |
| Signed in again | Another address and another key. What was sealed for the one before shows its sentence alone |
| No ids of a Firebase project in the package | `unavailable`, nothing sent; a build without reminders does not ask either. The settings say that this device cannot receive notifications while PetalBook is closed |
| Made-up ids, in airplane mode, the message handed to the receiver of Google's library | The library starts, and the notice comes |
| The same with the testers' build, which is shrunk as a release is | The same |

² With the interface and the engine of Core `f42bf472`.

**Not tested:** Google itself, so no real address, delivery or new address; a phone without Google's services; the server's own `/api/app/push`; 100 reminders and more; a real phone, and what makers add to save battery.

### The interface and the app together, without an account

Core `9aec74d1` as pinned, a debug package and PetalBook's own server with made-up data. Everything was pressed and typed in the interface, but for the 1,000 pages, which the engine's call made. Android 17 (API 37.2); rows marked with * also on Android 11, WebView 147.

| What | Result |
|---|---|
| First start in airplane mode, in without an account, a page, a file chosen in the system's picker, a second space, a quick note, a to-do with a time * | All there, also after the app was ended and started |
| "Remind me…" on a page, the time chosen there, the app ended * | On Android 17 the system's question came first. The notice came in the minute that was chosen, and a tap opened the page |
| A reminder of the pages of this device while the account's place is shown | The notice comes; a tap opens the to-dos of this device |
| Sign-in, the question to copy, "Copy to Account" * | Pages, the file (the same bytes) and to-dos are in the account once; the originals stay |
| 1,002 pages, the app ended while the server took them in * | Each page is in the account once. The to-dos were not copied; the window for copying offers them, and then they are there once |
| The same, ended before anything was sent | Android 11: nothing is in the account, and the interface does not say so. The window offers everything again |
| Both ways between the places, and a sign-out with a reminder in both lists | The account's list is gone, that of this device and its alarm stay, and so do its pages |
| An update from the package of `3bedb50`, signed in, with a note written without a network | Still signed in without a network; the note is there and is sent once |
| The testers' package of that commit, then the one with `9aec74d1` over it, in airplane mode | Installs over it; the step without an account opens the pages of this device. The emulator translates arm64, so the step takes some seconds |
| The system's back, the bar, dark mode, a screen of 720 × 1000 | As in the account's place; back on Home leaves the app. In the small window "Notifications" in the bar is cut short |

**Not tested:** a real phone, a sign-in in the testers' package, and the app ended while the to-dos are copied.

## The engine, before it was in the app

Core's Go engine with SQLite was tried as a library, bound with gomobile, in a test app of its own:
Android 14 (API 34, x86_64) on an emulator with 2 cores and 3 GB, made-up pages, on a computer with other work, so that times are rough. Core `a95d5fda`, built with
Go 1.27.5, unless another commit is named. The index had Core's limit for phones (`filestore.PhoneIndex`), and pages came in batches of 40 files.
Memory is what the process holds beyond files (`RssAnon` and swap), above the start of the measurement; the target is 60 MB. A save is to wait less than 1 s.

**What to know first:** the library is to be built with [Go's memory setting](#gos-memory-setting). Without it, 9 of 30 first intakes were over the target.

| First intake, three rounds each | Longest wait of a save | Memory as built | With the setting |
|---|---|---|---|
| 10,000 pages, empty store | 0.46 to 0.90 s | 41 to 69 MB | 40 to 43 MB |
| 10,000 pages, a page of one's own there | 0.52 to 0.83 s | 51 to 65 MB | 39 to 42 MB |
| 20,000 pages, empty store | 0.49 to 0.58 s | 55 to 63 MB | 51 to 55 MB |
| 20,000 pages, a page of one's own there | 0.47 to 0.52 s | 59 to 70 MB | 50 to 52 MB |

The 30 are the 12 of this table and 18 more, which looked for the cause of the memory. In one of the 18 a save waited 1.04 s; why is not known.

The index, with the commits before it (two or three rounds each):

| | Pages | `63639603` | `25e59ea1` | `0d738738` | `a95d5fda` |
|---|---|---|---|---|---|
| First index, memory | 10,000 | 81 to 90 MB | 41 to 49 MB | 42 to 50 MB | Not measured |
| First index, memory | 20,000 | 114 to 126 MB | 48 to 61 MB | 51 to 59 MB | 51 and 61 MB |
| Index built again, memory | 20,000 | 97 to 98 MB | 33 to 34 MB | 34 to 37 MB | 32 to 33 MB |
| Longest wait of a save meanwhile | 20,000 | 21.9 to 30.3 s | 21.3 to 56.8 s | 0.17, 0.37 and 1.59 s | 0.10 to 0.12 s |

| What | Result |
|---|---|
| The process killed in a first intake, 20 times: 8 while it is planned, 8 while files are placed, 4 after its end | None of 11,737 answered saves was lost, and each intake went on and ended whole |
| Killed while pages were saved, 7 times around the first index, of which 4 surely while it was built, and 7 times while it was built again and again (`0d738738`) | None of 1,861 answered saves was lost |
| A part received, then no network: a first copy, a later set with an unsent edit, one with an open draft | Taking in ends after 1 to 77 ms, and the processor is idle afterwards (4 to 16 ms in 70 s). With the network back all of it came, and what was not sent stayed so |
| A folder of 200 pages renamed or moved (`0d738738`) | 0.31 to 1.12 s |

### Go's memory setting

On Linux, Go gives memory back to the system at once. On Android it only marks it (`MADV_FREE`), and the system goes on counting it until
it needs it: 17 to 37 MB at the peak of an intake. `madvdontneed=1` makes Go give it back at once there too. The ways to set it, in Go 1.27.5:

| Way | Works | Why |
|---|---|---|
| `GODEBUG`, documented, set by the app with `Os.setenv` before the library is loaded | No: tried 3 times, and in one intake | On Android, Go starts a library with an empty list of environment variables of its own (`rt0_android_arm64.s`, `rt0_android_amd64.s`). It does not see the app's |
| `os.Setenv("GODEBUG", …)` in Go | No: tried 3 times | This setting is read only once, as Go starts |
| `//go:debug` in the main package, or `godebug` in `go.mod`, documented | No: the build stops | Only the settings listed in Go's `internal/godebugs` are allowed, and this one is not among them |
| `-ldflags "-X runtime.godebugDefault=…"` | **Yes:** tried 3 times, and in 15 intakes | The value is in the library before Go starts |

So the library is built with

```sh
gomobile bind -ldflags="-s -w -X runtime.godebugDefault=madvdontneed=1" …
```

This is the variable in which `go build` itself puts the defaults of `//go:debug`, but setting it by hand is not documented. Two things follow:

- **It takes the place of those defaults.** If the library ever has `//go:debug` lines, or a `go.mod` that asks for the defaults of an older Go, they
  are lost without a message. Then all of them belong in the one value, with commas between them (`go list -f '{{.DefaultGODEBUG}}'` shows them).
- **It can stop working without a message.** The linker says nothing about a variable that does not exist, and looking for the text in the library proves
  nothing: it can be there without any effect. Only the behaviour tells.

The check, for a test on a device or an emulator that runs with each new Go version, in Go, inside the app's process, before the engine is opened:

1. `debug.FreeOSMemory()`, then read `RssAnon` in `/proc/self/status` and `LazyFree` in `/proc/self/smaps_rollup`.
2. Take 32 MB, write one byte to each 4 KB, and read `RssAnon` again: it must have grown by more than 16 MB, or the check says nothing.
3. Let go of the block, `debug.FreeOSMemory()`, and read both again. The setting is in force when each is less than 16 MB above its first value.
   `RssAnon` is the one that decides; `LazyFree` only catches marked memory that the system has begun to take back.

Tried in the test app's process, 3 times for each way, 0.2 to 0.7 s each:

| | `RssAnon` still higher afterwards | `LazyFree` higher | The check says |
|---|---|---|---|
| As built | 39 to 43 MB | 34 MB | Not in force |
| `GODEBUG` set by the app before | 39 to 43 MB | 31 MB, once 0 | Not in force |
| `os.Setenv` in Go | 39 to 44 MB | 31 to 34 MB | Not in force |
| Built in with `-ldflags` | 2 to 6 MB | 0 | In force |

### Not verified

No phone, no arm64, no f2fs, and for these numbers only Android 14. Whether Android ends an app sooner for memory that is only marked. The setting
together with kills or a lost network. How the app asks the server again: the test app had its own way.

## Again

```sh
tools/dev-server/certs.sh                    # an authority for this computer alone
npm run dev:mock:accounts -- --port 21510    # in Core's web folder: the sample data
node tools/dev-server/server.mjs 21500 21510
scripts/dev-server.sh 21500 tools/dev-server/certs/authority.crt   # then build and install a debug build
adb reverse tcp:21500 tcp:21500
OUT=<a folder outside the repository> node tools/checks/first.mjs phone
```

For signing in, the server is PetalBook's own, in accounts mode with `--public-url` the address in `server.json`: `REAL=1 node tools/dev-server/server.mjs …`, then
`signin.mjs <check>…` and `appsignin.mjs <check>…`; the scripts say what they are given. `engine.mjs <check>…`, `writes.mjs <check>…` and `upgrade.mjs <check>…` are for the [engine](engine.md). `push.mjs <check>…` needs `<string name="dev_push_address" translatable="false">made-up</string>` in `dev/res/values`, and `PUSHES`, a file, for the script and for `server.mjs`, which then answers `/api/app/push` itself and writes down each request. For files `tools/files-app/build.sh` makes the app that gives them, and
`files.mjs <check>…` does the rest; it switches off other apps of the emulator that answer for files, and on again. `PETALBOOK_ORIGIN` counts for these tools as it does for the build.

`first.mjs` signs in, and the others go on from there: `changes.mjs`, `plugged.mjs`, `back.mjs`, `finger.mjs`, `held.mjs`, `starts.mjs`, `lost.mjs`,
`slow.mjs`, `start.mjs`, `refused.mjs`, `safe.mjs`, `windows.mjs`, `split.sh`, `sizes.mjs <check>…` and `palette.mjs`, which makes films. They need Node.js, `adb` and one device; `DEVTOOLS_PORT` and `SERVER_PORT` name other ports. They write
what they found to `results.jsonl`, beside the pictures. `scripts/dev-server.sh off` ends the debug builds' talk to this
computer.
