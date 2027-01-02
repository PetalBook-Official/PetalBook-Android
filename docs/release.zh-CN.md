# 发布

[English](release.md)

打一个标签就生成一个版本，点一次“发布”就送出。`v1.2.0-rc.1` 是候选版，给测试者；`v1.2.0` 是正式版，给所有人。

**目前只能发布候选版。** 测试版把空间保存在设备上，而正式版还没有引擎，做不到这一点：测试者换到正式版后将看不到这些空间。构建会拒绝正式版的标签并说明原因，不会送出任何内容。正式版有了引擎（`KEEPS_SPACES`）之后，这一限制自动消失。

1. `main` 上的 `v*` 标签启动 [`build.yml`](../.github/workflows/build.yml)：构建两个未签名的安装包，放进**草稿**版本，并附上校验和，以及由这次运行从这个标签构建的证明（attestation）。这里不再重复测试：同一个提交在 `main` 上没有通过这个工作流时，发布会停下。
2. 负责人检查草稿；如果官网安装包的密钥不在 GitHub 上，先给它签名（见下文）。
3. 发布草稿会启动 [`publish.yml`](../.github/workflows/publish.yml)。它先核对证明，然后签名并送出这些文件：

| | 候选版 | 正式版 |
|---|---|---|
| 服务器 | 环境中的 `TEST_SERVER` | 只能是 `server.json` 中的地址 |
| 构建 | `internal`：“PetalBook 测试版”，含引擎，仅 arm64 | `release` |
| Google Play | 内部测试 | 正式渠道，先给 10% 的手机，其余在 Play Console 中手动放开。第一个正式版直接给所有人，因为 Google 只对更新分阶段。同时送到内部测试 |
| 官网 | `<地址>/beta` | `<地址>/stable`，以及 `/beta`（除非那里的版本更高） |
| 之后 | | 以 `mode=release` 启动 PetalBook-Site 的“Publish” |

Google Play 和官网是两个独立的任务，一方缺少设置不影响另一方。`updates.json` 中没有地址时，候选版只送到 Google Play，正式版会被拒绝。

**可以重复运行**（Actions，“Publish”，“Run workflow”，选择标签）：已经正确的部分保持不变。已发布的版本不会重新构建，要改动就用新的版本号。

## 版本号

版本只由标签决定，不需要修改仓库。`versionCode` 由它算出：`(主 × 10000 + 次 × 100 + 修订) × 100 + 候选号`，正式版的候选号为 99。`1.2.0-rc.1` 是 1020001，`1.2.0` 是 1020099。
因此两个安装包的数字相同，重复运行时不变，并且随版本顺序增大；按运行次数计数则做不到这些。第二和第三个数字须小于 100，候选号须小于 99。
没有标签的构建不变：`0.1.0`，代码 2。

## 签名

[`scripts/sign-release.sh`](../scripts/sign-release.sh) 在 GitHub 和本机上都用于签名。**它先向 GitHub 核实这个包是由我们的工作流从这个标签构建的**，因为能修改版本文件的人可能换掉了草稿中的文件；为此需要已登录的 `gh` 和这个标签。`--built-here` 跳过这一步，只用于刚在同一台电脑上构建的包，绝不能用于下载的包。随后它会询问密码，检查结果，并与未签名的包逐个文件比较。官网的包只接受证书与 [`signing.json`](../signing.json) 一致的密钥。

- **上传密钥**（Google Play）：放在 GitHub 上。
- **App 签名密钥**（官网）：由负责人选择。
  - *放在 GitHub*，即 `APP_SIGNING_STORE`：全部自动完成。但拿到它的人可以签出手机会当作 PetalBook 的 App，而 Android 无法撤销密钥。
  - *留在负责人的电脑上*：不填写这两个 Secret。发布草稿之前运行：

    ```sh
    git fetch --tags
    gh release download v1.2.0 --pattern '*-android-unsigned.apk'
    scripts/sign-release.sh site PetalBook-1.2.0-android-unsigned.apk <App 签名密钥，.p12>
    gh release upload v1.2.0 PetalBook-1.2.0-android.apk
    ```

    没有这样做时，“Website”任务会停止并说明原因。此时附上文件，再次运行“Publish”即可。

## 第一次上传

手动上传过一个包之后，Google 供程序使用的接口才认识这个 App。在仓库所在的电脑上构建：

```sh
scripts/web.sh && scripts/engine.sh
PETALBOOK_ORIGIN=https://… PETALBOOK_FIREBASE=/path/to/google-services.json scripts/release-packages.sh --play 0.1.0-rc.1 ~/first
scripts/sign-release.sh --built-here play ~/first/PetalBook-0.1.0-rc.1-play-unsigned.aab <上传密钥，.p12>
```

最后一行由负责人运行：它会询问密码，生成 `~/first/PetalBook-0.1.0-rc.1-play.aab`。上传之前，要先在 Play Console 中把 App 签名密钥换成负责人自己的（“更改密钥”）：之后再换就不容易了，而且官网版与 Google Play 版将无法互相覆盖安装。
然后进入“内部测试”，“创建新版本”，上传并发布。**下一个版本是 `0.1.0-rc.2`**，用标签发布。只要 Google 仍把 App 视为草稿（可能持续到商店条目填写完整），“Google Play”任务就会把每个版本作为草稿留在控制台并说明，需要在那里手动发布。

## 撤下版本

Actions，“Publish”，“Run workflow”，选择标签，勾选“Withdraw”。

- 官网：该版本从 `stable` 和 `beta` 的列表中移除，固定链接和 `android.json` 回到前一个版本。通道中的第一个版本之前没有别的版本，只能发布更高的版本。
- Google Play：仍在分阶段发布的正式版会被暂停。已经给所有人的版本和候选版，只能用更高的版本替换。
- 已安装该版本的人会保留它，因为 Android 不安装更低的版本。PetalBook-Site 下次运行后显示前一个版本。

## 更换列表的密钥

把新公钥写进 `updates.json`，与旧公钥**并列**，用旧密钥签名并发布一个版本。从下一个版本起，`UPDATES_KEY` 为新密钥，`UPDATES_SECOND_KEY` 为旧密钥，列表带有两个签名。几乎没有人使用更早的 App 之后，再移除旧公钥和 `UPDATES_SECOND_KEY`。
前一个版本不认识的密钥会被拒绝。密钥被盗后使用 `UPDATES_OLD_KEY`，并对一个版本使用 `UPDATES_NEW_KEY_FOR`；只认识被盗密钥的 App 需要重新安装。

## 环境 `release`

| 名称 | | |
|---|---|---|
| `TEST_SERVER` | Secret | 候选版的服务器地址，`https://…` |
| `FIREBASE_FILE` | Secret | `google-services.json` 的内容；没有它，App 关闭时收不到通知 |
| `PLAY_SERVICE_ACCOUNT` | Secret | 服务账号的密钥文件（JSON） |
| `PLAY_UPLOAD_STORE`、`PLAY_UPLOAD_STORE_PASSWORD` | Secret | 上传密钥：`base64 -w0 upload.p12`，以及它的密码 |
| `APP_SIGNING_STORE`、`APP_SIGNING_STORE_PASSWORD` | Secret | App 签名密钥，形式相同；或者两个都不填 |
| `UPDATES_KEY` | Secret | 列表的私钥，完整的 PEM 文件。与桌面版的不同 |
| `UPLOAD_HOST`、`UPLOAD_PORT`、`UPLOAD_USER`、`UPLOAD_KEY`、`UPLOAD_HOST_KEY` | Secret | 与 PetalBook-Desktop 相同 |
| `TAILSCALE_CLIENT_ID`、`TAILSCALE_AUDIENCE`、`TAILSCALE_TAG` | Secret | 同上，联合身份要为本仓库另建 |
| `SITE_APP_CLIENT_ID`、`SITE_APP_KEY` | Secret | 同上；没有时不会更新官网 |
| `UPDATES_SECOND_KEY` | Secret | 仅在更换密钥期间 |
| `UPDATES_OLD_KEY`、`UPDATES_NEW_KEY_FOR` | 变量 | 仅在密钥被盗之后 |

任务开始时会列出缺少的项目，此时还没有送出任何内容。Gradle 及其插件只能看到前两项，而这两项本来就会写进安装包：**拿到候选版安装包的人可以从中读出测试服务器的地址。** 登录了 GitHub 的任何人都能从工作流的产物中得到它（只保留一天），候选版发布后则所有人都能得到。日志中不会显示这个地址。

## 未测试

GitHub 上的工作流、真实的 Google Play、真实的服务器和专用网络，以及真实的密钥。已在电脑上试过：两种安装包、用临时密钥签名、按桌面版的规则通过 ssh 发布到本机服务器，以及用模拟接口代替 Google Play。

## 负责人要做的事（按顺序）

Google Play 内部测试：

1. Play Console，“应用签名”，“更改密钥”：在上传第一个包之前交出 App 签名密钥。
2. 用测试服务器的地址构建第一个包，并用上传密钥签名（见上文）。
3. 上传到“内部测试”，发布，并把链接发给测试者。
4. 把 `signing.json` 中的证书指纹填入测试服务器的 `assetlinks.json` 和 Google 登录的注册信息。

以后用标签发布：

5. GitHub：为 `v*` 标签建立规则集，只允许负责人创建、修改和删除。
6. GitHub：建立环境 `release`，“Selected branches and tags”，只有标签规则 `v*`。须在第一个标签之前完成。
7. Google Cloud：建立服务账号和密钥文件，并启用 Google Play Android Developer API。
8. Play Console，“用户和权限”：邀请该账号，仅限这个 App，授予发布到测试渠道和正式渠道的权限。
9. 填写 `TEST_SERVER`、`FIREBASE_FILE`、`PLAY_SERVICE_ACCOUNT`、`PLAY_UPLOAD_STORE` 和 `PLAY_UPLOAD_STORE_PASSWORD`。
10. 在 `main` 上打标签 `v0.1.0-rc.2`，检查草稿并发布。

官网：

11. 为列表生成两个密钥，一个日常使用，一个离线备用（[updates.zh-CN.md](updates.zh-CN.md#发布之前)）；把前者填为 `UPDATES_KEY`。
12. 把两个公钥和地址写进 `updates.json`。
13. 服务器：建立 `android/stable` 和 `android/beta`，并启用 `nginx-http.conf` 中的 `android/android-apk` 一行（PetalBook-Desktop，`deploy/updates`）。
14. Tailscale：为本仓库的环境 `release` 建立联合身份。
15. 填写 `UPLOAD_*` 和 `TAILSCALE_*`。
16. 决定 App 签名密钥放在哪里：填写 `APP_SIGNING_STORE` 及其密码，或者手动签名。
17. 允许官网的 GitHub App 在此使用：`SITE_APP_CLIENT_ID`、`SITE_APP_KEY`。

第一个正式版：

18. 等正式版有了引擎，再把正式地址写进 `server.json`。
19. Google Play：填完商店条目；个人账户还要完成 12 人、14 天的封闭测试（[test-build.zh-CN.md](test-build.zh-CN.md#公开发布之前)）。
20. 打标签 `v1.0.0`，发布草稿，之后在 Play Console 中逐步提高比例。
