# 官网版 App 自行更新

[English](updates.md)

同一个 App 有两种构建，包名、版本和签名都相同，可以互相覆盖安装，手机上的内容不会丢失。

| | `play` | `site` |
|---|---|---|
| 来源 | Google Play | PetalBook 官网的 APK |
| 由谁更新 | Google Play | App 自己，方式见下文 |
| `update.store` | App 在 Google Play 中的页面 | 更新本身，不会打开商店 |
| `update.state`、`update.check`、`update.download`、`update.restart`，事件 `update.changed` | 没有 | 构建时写有地址就有 |

Google Play 不允许来自商店的 App 自行更新，也不允许为此申请安装软件包的权限（[设备和网络滥用](https://support.google.com/googleplay/android-developer/answer/16559646)、
[REQUEST_INSTALL_PACKAGES](https://support.google.com/googleplay/android-developer/answer/12085295)）。因此更新程序、它的两项权限、窗口和接收器只在 `app/src/site` 中。
生成每个安装包之前，`app/build.gradle.kts` 中的 `CheckUpdater` 都会检查它的 manifest 和依赖库：给 Google Play 的构建含有其中任何一项就停止，官网的构建缺少任何一项也停止。

规则与桌面版相同（见[它的 `docs/updates.md`](https://github.com/PetalBook-Official/PetalBook-Desktop/blob/main/docs/updates.md)），下面只有 Android 做法不同的地方与它不同。

## 地址和密钥

本仓库根目录的 `updates.json` 写有地址和公钥，构建时编入 App。地址为 `null` 时没有更新程序：页面不会得知有更新功能，界面上什么也不显示。**这时不能生成官网的发布版**（`checkSite`）：不能自行更新的版本会一直停留在旧版。

- 地址使用 https，末尾没有斜杠。页面和服务器都不能指定别的地址。
- 地址下有 `stable` 和 `beta` 两个文件夹。App 读哪一个由版本决定：`1.2.0` 读前者，`1.2.0-rc.1` 这样的候选版读后者。正式版如果高于 `beta` 中已有的版本，也会放进 `beta`，测试者可以从最后一个候选版升级到它；
  之后这台手机读 `stable`。
- 可以写多个密钥，以便更换：先发布一个同时认识新旧密钥的版本，再用两个密钥一起签署列表，等旧版本不再使用后只用新的。
- **试用时**，构建时用 `PETALBOOK_UPDATES='{"address":"https://localhost:8443","keys":["…"]}'` 或 `petalbook.updates` 代替这个文件。只有调试版接受，而且只能指向本机；它没有上述两个文件夹。

## 列表

`<地址>/<通道>/updates.json`，最大 1 MiB：

```json
{ "signed": "<列表的文本>", "signatures": ["<Base64>"] }
```

签名是 Ed25519，对象是字节 `petalbook-android-updates-v1\n` 加上 `signed` 的文本。桌面版的列表以别的文字开头，所以两个 App 都不会接受对方的列表。有一个签名出自 App 所知的一个密钥即可，列表可以带多个签名。文本如下：

```json
{
  "v": 1,
  "channel": "stable",
  "serial": 12,
  "releases": [
    {
      "version": "1.1.0",
      "code": 14,
      "date": "2027-02-01",
      "packages": [{ "os": "android", "name": "PetalBook-1.1.0-android.apk", "size": 31457280, "sha512": "<十六进制>", "system": 30 }]
    }
  ]
}
```

- `channel` 必须是 App 所读的通道，`stable` 的列表中不能有候选版：给测试者的列表不能冒充给所有人的列表。
- 安装包与列表放在一起；名称只含字母、数字、`.`、`_` 和 `-`。
- `serial` 随每份列表增大，每个通道单独计数。比 App 在该通道见过的更小时拒绝；超过一百万也拒绝，否则后面不再有可用的编号。App 从自己的状态和保存下来的上一份列表得知这个数。
- `code` 是 `versionCode`，只由它决定哪个更新，Android 也以它为准。`version` 供人阅读。
- `system` 是能运行的最低 API 级别。较旧的系统会得到适合它的最新版本。
- `arch` 可以没有；有时是 Android 所用的 ABI 名称，用于只含一种架构机器码的安装包。
- 任何一项写错，整份列表都会被拒绝。撤下的版本不再提供，已经下载的会删除。

能控制该地址或网络的人可以扣住新列表，这时看起来与离线相同。

**由谁验证签名。** Android 13 起才有 Ed25519，而 App 从 Android 11 开始支持。Core 的引擎可以验证，但发布版还没有引擎，而且为一个函数要增加 26 MB。因此使用 Google 的 [Tink](https://github.com/tink-crypto/tink-java)：
它有人维护，并带有自己的 Java 版 Ed25519。只有官网的构建含有它。另一个小型库 2018 年之后没有新版本，还会接受被改动过的签名。

## 过程

1. 启动 30 秒后获取列表，之后 App 在前台时每 4 小时获取一次，同一时间只进行一次检查。失败后过 10 分钟再试，间隔逐渐延长到 4 小时。**没有后台服务：** 没有人打开的 App 不会检查。
2. 安装包存入 `no_backup/updates`。中断后从停下的地方继续，App 被结束过也一样。在按流量计费的网络上只提示有新版本，等用户要求后才下载；下载途中变为计费网络时会停下。Android 要另存一份，所以需要两倍于安装包的空间。
3. 与列表核对大小和 SHA-512，再由 Android 读取安装包：必须是这个 App，`versionCode` 与列表一致并高于正在运行的版本，签名证书与正在运行的 App 完全相同。不符合的会删除，并且不再下载。
4. App 提示新版本已就绪。**它从不自行安装。**
5. **重启**（`update.restart`）：App 自己的窗口（`UpdateActivity`）盖住页面。
   - 如果还有文件正在保存，先询问。
   - 第一次时，Android 要求用户允许这个 App 安装软件包。窗口会说明并打开相应的设置页。用户允许时 Android 可能会结束 App；窗口随后恢复并继续。
   - 安装包还在读取时，返回键会取消安装。交给 Android 之后，直到它完成安装或发出询问，返回键都不起作用：App 随时可能被结束，这时不应有人在输入。
   - Android 的询问如果在 App 不在前台时到来，会保留下来，用户从最近使用的 App 返回时再显示。点按 App 图标则回到页面：安装结束，新版本仍然就绪。
   - 在把任何内容交给 Android 之前先关闭页面，并且只在有其他窗口盖住页面时关闭。网页视图可能在一分钟之后才写入页面保存的内容，而页面关闭时会立即写入。页面所在的位置会记下来。
   - 再检查一次安装包，并对 Android 实际收到的字节重新计算哈希（`PackageInstaller`）。
   - Android 12 起不再询问。更早的版本，以及 Android 认为需要时，会出现系统自己的询问。
6. Android 结束 App，换上新版本。随后 App 自动打开，回到原来的页面。Android 11 不允许这样做，需要用户自己打开，同样会回到那个页面。

用户拒绝时回到原来的页面，新版本仍然就绪。

设备上最多只有一个安装包。新版本运行后会删除安装它所用的文件。

发送的只有对这些文件的请求，`User-Agent: PetalBook/<版本> (android; <abi>)`：没有 cookie，没有标识符，也没有账户或页面的任何信息。与所有请求一样，服务器能看到网络地址。不跟随重定向。

## 出错时

- 没有网络、列表被拒绝、存储空间不足、安装包不符：正在运行的版本继续使用，稍后再试。状态中的 `problem` 说明是哪一种。
- Android 拒绝安装时，在同一个窗口中说明。失败三次后不再尝试这个安装包；空间不足不计入。
- **不能退回上一个版本。** Android 不会用较低的 `versionCode` 覆盖较高的，而删除 App 会一并删除它的数据。有问题的版本要用更高的版本修复。`returnedFrom` 始终为 `null`。
- 手机上先有 Google Play 的 App，再安装这个包：由 Android 决定接受谁的更新，安装另一个来源的更新前可能会询问。App 对此不作说明。

## 给页面的状态

与桌面版相同（[Core 的 `docs/design/apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md) §7.9），`mode` 为 `'self'`。`update.check` 在得知有没有新版本之后回答。没有就绪的版本，或 App 不在前台时，`update.restart` 为 `denied`。

页面通过 `nav.bar` 的 `updateReady` 说明有新版本就绪，App 随后在[底部栏](shell.zh-CN.md#底部栏)的“我的”上显示一个圆点。

[对服务器来说过旧的 App](shell.zh-CN.md#版本过旧的-app) 所显示的提示栏，在这个构建中会调用 `update.check` 并打开“关于”，更新就在那里。`update.store` 仍然列出，供需要它的页面调用：它会检查更新并下载；因为是用户要求的，所以不论网络是否计费。结果由 App 自己的提示说明，最后带有“安装”按钮。已有就绪的版本时直接开始安装。

## 发布之前

1. 确定地址并写入本仓库的 `updates.json`。服务器上两个文件夹各自的 `updates.json` 都不能被缓存，服务器最好支持 `Range`。
2. 生成两个密钥，一个日常使用，一个离线备用，不要在构建服务器上生成：`openssl genpkey -algorithm ed25519 -out updates-key.pem`。两个都丢失后，已安装的 App 都无法再更新。它与桌面版的密钥不是同一个。
   `node scripts/update-list.mjs key --key updates-key.pem` 输出公钥；两个公钥都写入 `updates.json`。
3. 两种构建使用同一个 App 签名密钥：Google Play 要改用负责人的密钥（见 [test-build.zh-CN.md](test-build.zh-CN.md#google-play-的内部测试)）。**用别的密钥签名的 APK 永远无法更新**，只能删除，未发送的内容也会随之丢失。
4. 其余由标签完成：见 [release.zh-CN.md](release.zh-CN.md)。试验时也可以用 `scripts/update-list.mjs` 手动生成和修改列表。
5. 完成[各项检查](checks.zh-CN.md#app-自行更新)。
