# 参与贡献

[English](CONTRIBUTING.md)

这里适用与 PetalBook Core 相同的规则，包括贡献者许可协议（CLA），见 Core 的
[`CONTRIBUTING.zh-CN.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/CONTRIBUTING.zh-CN.md)。

页面编辑器和网页版其他部分的改动请提交到 Core；本仓库只有原生 App。

## 工作规则

- **分支**从最新的 `origin/main` 开始，每个任务一个。不直接推送到 `main`，已推送的历史不改写。
- **App 不改动随包带来的 Core 网页**：不另存副本，也不往页面里加样式或脚本。`bridge.js` 只提供约定的对象，读取
  历史记录中的位置，丢弃来得太迟的返回，
  并接管要保存的文件和其他网站的链接。
- **约定只有一处**，即 Core 的 `docs/design/apps.md` §7。同一个调用或事件，在这里和在 iOS 版里名称相同、行为相同。
  App 需要改约定时，先向 Core 提出。
- **做判断的代码与 Android 分开**：`Origin`、`Route`、`Call`、`Edges`、`Back`、`BackGesture`、`Start`、`Pictures`、`BarPlace`、`Palette`、`Look`、`Fade`、`Presence`、`Retry`、`RowChange`、`SigningOut`、`Elsewhere`、`FileName`、`Download`、`Picking`、`MenuChoice`、`MenuTurn`、`MenuPlace`、`FieldWait`，以及 `site` 中的 `UpdateList`、`UpdateFetch`、`UpdateRecord`、`PackageSays`、`Updates` 是普通的 Kotlin，有单元测试。
  改变行为时，先改这些测试。
- **本仓库是公开的。** 不写入内部地址、电脑名、邮箱、本机路径、证书或密钥，截图里也不能有。只用 Core 的示例数据测试，
  不用真实账户。
- **没有试过的写“未测试”**，不写“应该可以”。结果要写明设备或模拟器、Android 版本和 WebView 版本。
- 负责人同意之前，**不向 Google Play 提交任何东西**，也不生成签名密钥或上传密钥。
- **文档**有英文（`X.md`）和中文（`X.zh-CN.md`），两份一起改。

## Gradle 和依赖库

只来自 gradle.org、Google 的 Maven 和 Maven Central：`settings.gradle.kts` 里没有别的来源，插件也一样。版本都是固定的，
`gradle/verification-metadata.xml` 记着构建所用文件的 SHA-256。校验和不同，或者文件不在清单里，构建就会停止。

换用其他版本的库或 Android 插件时，先改写明版本的地方，再运行：

```sh
./gradlew --write-verification-metadata sha256 testPlayDebugUnitTest testSiteDebugUnitTest lintPlayDebug lintSiteDebug lintPlayRelease lintSiteRelease assembleDebug bundlePlayRelease
```

然后看清单里改了什么。`aapt2` 在 macOS 和 Windows 上是另外的文件，这两个校验和要手动加上。版本没变而校验和变了，就应停下来查明原因。

换用其他版本的 Gradle 时，从 [gradle.org](https://gradle.org/release-checksums/) 取校验和：

```sh
./gradlew wrapper --gradle-version <版本> --gradle-distribution-sha256-sum <校验和>
```

要运行两次，因为第一次写出的仍是旧版本的文件。然后把 `gradle/wrapper/gradle-wrapper.jar` 与同一页上 wrapper 的校验和比较。CI 也会比较。

lint 报告的问题要修好，有警告构建就会停止。如果它判断有误，就只在那一处注明并写出理由。整项关闭的只有三项，它们只提示某样东西有更新的版本。

## 换用更新的 Core

把提交写进 `core.json`，运行 `scripts/web.sh`，再按 [`docs/checks.zh-CN.md`](docs/checks.zh-CN.md) 检查一遍。
包内界面与 `core.json` 所写的提交不一致时，构建会失败。

同时看 Core 的三处：服务器给页面的安全策略（`client/webui/webui.go`），`Carrier.kt` 里有同样的一份；路由在哪里保存历史记录的位置
（`history.state.idx`），`bridge.js` 会读取它。第三处是页面怎样滑动（`web/src/components/ui/slide.ts`）：`BarSlide.kt` 里有同样的数值。
