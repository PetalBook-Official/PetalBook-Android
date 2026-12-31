<picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg"><img src="docs/images/logo-light.svg" height="48" alt="PetalBook"></picture>

# PetalBook Android 版

[English](README.md)

Android 手机、平板和折叠屏上的 PetalBook。

**状态：App 内置网页界面，有底部栏，接上了系统返回，可以用密码或邮件验证码登录（服务器登记这个 App 之后，也可以用第三方账户），能选择、保存和分享文件。还不连接官方服务器，也没有可以安装的版本。**

## 本仓库的内容

一层薄的原生外壳，内容使用 PetalBook 自己的网页界面。界面来自
[PetalBook Core](https://github.com/PetalBook-Official/PetalBook-Core)，随 App 一起打包，只有数据来自服务器。

- **原生**：窄窗口的底部栏、返回、窗口边缘、页面周围的深浅色，选择、保存和分享文件。以后还有：通行密钥、快速记录。
- **引擎**：Core 的引擎，以库的形式内置。它把选定的空间保留在设备上，没有网络时也能阅读。目前只在测试用的版本中。
- **网页版**：其余全部。新功能只在网页版写一次，所有平台都能使用。

设计见 Core 的
[`docs/design/apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md)，其中 §7 是
App 与网页内容之间的约定。写这个 App 之前的测量结果见
[`docs/design/android-web-view.zh-CN.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/android-web-view.zh-CN.md)。

- [`docs/shell.zh-CN.md`](docs/shell.zh-CN.md)：外壳的行为
- [`docs/packaged-web.zh-CN.md`](docs/packaged-web.zh-CN.md)：包内的界面，以及哪些请求可以通过
- [`docs/engine.zh-CN.md`](docs/engine.zh-CN.md)：引擎、它的构建方法，以及 App 围绕它所做的事
- [`docs/test-build.zh-CN.md`](docs/test-build.zh-CN.md)：测试版的构建，以及 Google Play 需要什么
- [`docs/release.zh-CN.md`](docs/release.zh-CN.md)：怎样把一个版本发布到 Google Play 和官网
- [`docs/updates.zh-CN.md`](docs/updates.zh-CN.md)：官网版 App 怎样自行更新，以及与 Google Play 版的区别
- [`docs/checks.zh-CN.md`](docs/checks.zh-CN.md)：检查了什么、在什么设备上、怎样重做

## 系统要求

Android 11 或更高版本，Android System WebView 140 或更高版本。WebView 太旧时，App 会请用户更新。

## 构建

需要 JDK 21 和 Android SDK（平台 36）；构建界面还需要 git，以及 Core 所要求版本的 Go 和 Node.js；构建引擎还需要 `scripts/engine.sh` 中写明的 NDK。

```sh
scripts/web.sh                 # 按 core.json 中的提交构建 Core 的界面
scripts/engine.sh              # 按同一提交构建 Core 的引擎
./gradlew testPlayDebugUnitTest lintPlayDebug assemblePlayDebug
```

请先装好 SDK 的 platform 36 和 build tools 36.0.0：构建不会下载 SDK 的任何部分。`./gradlew bundlePlayRelease` 生成给商店用的安装包，不带签名。调试版还有官网的构建：`assembleSiteDebug`。

## 许可

AGPL-3.0，与 Core 相同（见 `LICENSE`）。贡献条件与 Core 相同，见 [`CONTRIBUTING.zh-CN.md`](CONTRIBUTING.zh-CN.md)。
底部栏的图标是 Google 的 [Material Symbols](https://github.com/google/material-design-icons)，采用 Apache License 2.0。
