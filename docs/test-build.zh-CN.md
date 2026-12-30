# 测试版的构建

[English](test-build.md)

测试版与发布版只有三点不同：服务器地址在构建时给出；处处标明是测试版；用本机的调试密钥签名，可以手动安装。无法从电脑上查看它的页面。

## 怎样构建

```sh
scripts/web.sh
scripts/engine.sh
PETALBOOK_ORIGIN=https://notes.example:8443 ./gradlew assemblePlayInternal   # 手动安装用
PETALBOOK_ORIGIN=https://notes.example:8443 ./gradlew bundlePlayInternal     # Google Play 接受的格式
```

安装包在 `app/build/outputs/apk/play/internal/app-play-internal.apk` 和 `app/build/outputs/bundle/playInternal/app-play-internal.aab`。

- **没有给出地址时，构建会停止**并说明原因，不会改用 `server.json` 里的地址。
- **发布版正好相反**：如果电脑上还设着与 `server.json` 不同的地址，构建会停止。
- 也可以不用环境变量，把 `petalbook.origin=…` 写进仓库之外的 `~/.gradle/gradle.properties`。**地址不能写进本仓库的任何文件**，也不能写进
  合并请求。拿到安装包的人可以从中读出地址。
- 服务器的证书必须是 Android 本身信任的，域名也要让测试者能访问。App 不信任手动添加的证书机构。

### App 关闭时的通知

这些通知经过 Google 的 Firebase Cloud Messaging，App 需要知道该项目的公开标识。它们在 Google 自己的文件 `google-services.json` 中：Firebase 控制台，项目设置，Android 应用 `app.petalbook.android`。这个文件放在仓库之外，
构建时说明位置：

```sh
PETALBOOK_FIREBASE=/path/to/google-services.json ./gradlew …   # 或在 ~/.gradle/gradle.properties 中写 petalbook.firebase=…
```

- 只使用其中四个值：`mobilesdk_app_id`、`current_key`、`project_id`、`project_number`。它们是公开的，拿到安装包的人都可以读出。**服务账号的密钥文件是另一个文件，只能放在服务器上，绝不能放进 App。**
- 没有这个文件也能构建，App 会说明关闭时无法收到通知。文件中没有这个 App 时，构建会停止。
- 测试版和发布版连接不同的服务器，每个服务器通过自己的项目发送：给每个构建使用相应服务器的那一份文件。
- App 不含 Google Analytics，项目中也不需要开启。
- 填写 Google Play 的“数据安全”时：App 会有“设备或其他 ID”，用于应用功能，传输时加密，并且只在允许通知之后。

| | 测试版 | 发布版 |
|---|---|---|
| 名称 | PetalBook 测试版，英文为 PetalBook Test | PetalBook |
| 图标 | 带有“TEST”字样的横条 | 没有 |
| 版本 | `0.1.0-test` | `0.1.0` |
| `shell.info` 的 `channel` | `test` | `release` |
| 包名 | `app.petalbook.android` | 相同 |

因为包名相同，一部手机上只能装其中一个。签名密钥不同时，Android 不允许直接覆盖安装，必须先卸载，还没有发到服务器的内容也会随之删除。
手动安装的包和从 Google Play 安装的包之间也是这样。

## Google Play 的内部测试

**目前没有向 Google 提交过任何东西，也没有为此生成密钥。** 这两件事都要由负责人来做。

以下要求于 2026-12-24 查自 Google 的官方页面。这些要求经常变化，开始之前请再看一遍。

### 需要负责人准备的

| 内容 | 说明 | 内部测试是否需要 |
|---|---|---|
| [开发者账户](https://support.google.com/googleplay/android-developer/answer/6112435) | 年满 18 岁，一次性付 25 美元，并验证身份。个人账户还要通过 Play Console 的手机 App 证明有一部真实的 Android 手机。[组织账户](https://support.google.com/googleplay/android-developer/answer/13634885)需要邓白氏编码（D-U-N-S），可免费申请 | 需要 |
| [App 条目](https://support.google.com/googleplay/android-developer/answer/9859152) | 名称、包名、语言、类型选“应用”而不是“游戏”、免费或付费、联系邮箱，并同意 Google 的政策、美国出口法律和 Play 应用签名条款。**包名以后不能修改，也不能再次使用** | 需要 |
| [由 Google 签名](https://support.google.com/googleplay/android-developer/answer/9842756) | 手机上看到的签名密钥由 Google 生成并保管。负责人自己生成一个上传密钥（RSA，2048 位以上），保存在仓库之外。上传密钥丢失后可以请 Google 更换 | 需要 |
| [测试者的邮箱](https://support.google.com/googleplay/android-developer/answer/9845334) | 测试者 Google 账户的邮箱列表，最多 100 人。由负责人把链接发给他们；在商店里搜索不到这个 App | 需要 |
| [隐私政策](https://support.google.com/googleplay/android-developer/answer/9859455) | 一个公开的网址，商店条目和 App 里都要有 | 官方页面没有说内部测试可以免除，最好准备好 |
| [数据安全](https://support.google.com/googleplay/android-developer/answer/10787469) | App 收集哪些数据、用途、传输时是否加密、怎样要求删除 | 只做内部测试时不需要；其他任何轨道都需要 |
| [删除账户](https://support.google.com/googleplay/android-developer/answer/13327111) | App 内的入口，以及一个公开网页，供已经卸载 App 的人使用 | 与“数据安全”一起填写 |
| [“应用内容”](https://support.google.com/googleplay/android-developer/answer/9859455)的其余部分 | 是否有广告、面向的年龄、内容分级问卷；App 需要登录，所以还要给 Google 的审核人员提供一个账户 | 条目没有填完也可以开始内部测试 |

### 上传

1. 增大 `app/build.gradle.kts` 里的 `versionCode`：每个数字 Google 只接受一次。
2. 在 Android Studio 里选“Generate Signed App Bundle”，使用上传密钥，构建类型选 `internal`。**Google Play
   [不接受](https://developer.android.com/studio/publish/app-signing)用调试密钥签名的包**，而只运行 `bundlePlayInternal` 得到的正是这种包。
3. 把 AAB 放进“内部测试”轨道，再把链接发给测试者。几分钟后即可安装；首次上传时，临时名称可能会显示最多 48 小时。

`targetSdk` 是 36，符合 Google 自 2026-08-31 起对新 App 的[要求](https://support.google.com/googleplay/android-developer/answer/11926878)。

### 公开发布之前

**2023-11-13 之后创建的个人账户**，要先做一次[封闭测试](https://support.google.com/googleplay/android-developer/answer/14151465)：
至少 12 名测试者，连续参加 14 天；中途退出再加入的，重新计算。**内部测试不算在内。** 之后由负责人申请公开发布的权限，通常七天内有答复。
这一页没有提到组织账户。
