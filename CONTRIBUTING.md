# Contributing

[简体中文](CONTRIBUTING.zh-CN.md)

The same rules as PetalBook Core apply here, including its contributor licence agreement (CLA): see Core's
[`CONTRIBUTING.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/CONTRIBUTING.md#contributor-licence-agreement).

Changes to the page editor or the rest of the web app go to Core; this repository holds the native app only.

## Working rules

- **Branches** start from the newest `origin/main`, one for each task. Nothing is pushed to `main` directly, and pushed
  history is not rewritten.
- **The app never changes Core's web on its way in:** no copy of it, and no styles or scripts put into the page.
  `bridge.js` offers the contract's object and reads one color, and does nothing else.
- **The contract has one home,** Core's `docs/design/apps.md` §7. A call or an event has the same name and does the same
  here and in PetalBook for iOS. What this app needs changed there is asked for in Core first.
- **What decides is apart from Android:** `Origin`, `Route`, `Call`, `Edges`, `Back`, `BackGesture`, `Pictures` and `Ground` are plain Kotlin with
  unit tests. A change of behaviour starts with one of these tests.
- **This repository is public.** No private addresses, names of computers, e-mail addresses, local paths, certificates or
  keys, and none in screenshots. Test with Core's sample data, never with a real account.
- **What was not tried is "not tested"**, not "should work". A result names the device or the emulator, the version of
  Android and that of the WebView.
- **Nothing goes to Google Play,** and no signing or upload key is made, before the owner has agreed.
- **Documents** are in English (`X.md`) and in Chinese (`X.zh-CN.md`). Change both together.

## A newer Core

Put the commit into `core.json`, run `scripts/web.sh`, and go through [`docs/checks.md`](docs/checks.md). The build
refuses an interface of another commit than the one named there.

Look at two things in Core at the same time: the policy its server gives the page (`client/webui/webui.go`), which
`Carrier.kt` repeats, and where the router keeps the place of an entry (`history.state.idx`), which `bridge.js` reads.
