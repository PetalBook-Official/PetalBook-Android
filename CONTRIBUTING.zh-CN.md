# 参与贡献

[English](CONTRIBUTING.md)

这里适用与 PetalBook Core 相同的规则，包括贡献者许可协议（CLA），见 Core 的
[`CONTRIBUTING.zh-CN.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/CONTRIBUTING.zh-CN.md)。

页面编辑器和网页版其他部分的改动请提交到 Core；本仓库只有原生 App。

## 工作规则

- **分支**从最新的 `origin/main` 开始，每个任务一个。不直接推送到 `main`，已推送的历史不改写。
- **App 不改动随包带来的 Core 网页**：不另存副本，也不往页面里加样式或脚本。`bridge.js` 只提供约定的对象，并读取一个颜色，
  不做别的。
- **约定只有一处**，即 Core 的 `docs/design/apps.md` §7。同一个调用或事件，在这里和在 iOS 版里名称相同、行为相同。
  App 需要改约定时，先向 Core 提出。
- **做判断的代码与 Android 分开**：`Origin`、`Route`、`Call`、`Edges`、`Back`、`BackGesture`、`Pictures`、`Ground` 是普通的 Kotlin，有单元测试。
  改变行为时，先改这些测试。
- **本仓库是公开的。** 不写入内部地址、电脑名、邮箱、本机路径、证书或密钥，截图里也不能有。只用 Core 的示例数据测试，
  不用真实账户。
- **没有试过的写“未测试”**，不写“应该可以”。结果要写明设备或模拟器、Android 版本和 WebView 版本。
- 负责人同意之前，**不向 Google Play 提交任何东西**，也不生成签名密钥或上传密钥。
- **文档**有英文（`X.md`）和中文（`X.zh-CN.md`），两份一起改。

## 换用更新的 Core

把提交写进 `core.json`，运行 `scripts/web.sh`，再按 [`docs/checks.zh-CN.md`](docs/checks.zh-CN.md) 检查一遍。
包内界面与 `core.json` 所写的提交不一致时，构建会失败。

同时看 Core 的两处：服务器给页面的安全策略（`client/webui/webui.go`），`Carrier.kt` 里有同样的一份；路由在哪里保存历史记录的位置
（`history.state.idx`），`bridge.js` 会读取它。
