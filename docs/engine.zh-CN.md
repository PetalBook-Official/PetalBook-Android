# 引擎：保留在设备上的空间

[English](engine.md)

Core 的手机引擎（`client/phone`）把选定的空间保留在设备上，并与服务器保持同步，没有网络时也能阅读和写入。App 以库的形式内置它，为已登录的人打开，并用它回答页面的 `/device/api/…`。页面与 App 之间说什么，由 Core 的约定决定（
[`apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md) §7、
[`server-spaces-offline.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/milestones/server-spaces-offline.md) §7，以及
[`api.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/api.md) 的“Kept spaces on a phone”）。

**现状：可以阅读和写入，只在调试版和测试版中**（`app/build.gradle.kts` 里的 `KEEPS_SPACES`，全部由这一个常量决定）。正式版里既没有这个库，也不列出这些调用，Core 的界面在那里不显示任何与保留空间有关的内容。

| 位置 | 内容 |
|---|---|
| `engine/bind` | 很薄的一层 Go，让 gomobile 能提供给 Kotlin：字符串、字节，以及只有一个词的错误 |
| `engine/emulator` | x86_64 的库另外需要的部分 |
| `scripts/engine.sh` | 全部构建到 `vendor/engine`，git 忽略该文件夹 |
| `Engine`、`GoEngine` | App 对引擎的要求，以及用这个库实现的版本 |
| `EngineKeeper` | 打开的是谁的引擎，页面能从中得到什么 |
| `LocalEngine`、`LocalKeeper` | [此设备上的页面](#此设备上的页面) |
| `Exports`、`SystemSaver` | 把未发送的内容做成文件，以及保存文件的系统窗口 |
| `EngineRequest`、`NetworkWatch` | 引擎发给服务器的请求，以及当前网络的情况 |

## 构建

```sh
scripts/engine.sh [含有该提交的 Core 克隆]
```

需要 git、Go，以及脚本中写明的 NDK（放在 `ANDROID_NDK_HOME` 或 `ANDROID_HOME`）。Core 用的是 `core.json` 中的提交，与界面相同；如果已有的库属于另一个提交，Gradle 构建会停止。修改 `core.json` 后，如果 Core 的模块有变化，在 `engine/` 里运行 `go mod tidy`。

相同的源码得到相同的字节，与在哪个文件夹构建无关：Go、NDK 和 gomobile 的绑定都固定了版本，路径和构建标识不写入。脚本会输出大小和 SHA-256。

| Core `71c8d8c6`，Go 1.27.5，NDK r28c | 在安装包中 | 压缩后，约等于下载增加的大小 |
|---|---|---|
| `arm64-v8a` | 24.0 MB（24,007,712 字节） | 9.3 MB |
| `x86_64`，用于模拟器，只在调试版中 | 26.0 MB（26,036,992 字节） | 10.1 MB |

- **16 KB 的内存页**：较新的设备使用。脚本会检查库，不符合时停止。
- **`madvdontneed=1`** 已编入。没有它时，Android 上的 Go 只把不再需要的内存做个标记，系统仍算作 App 占用。
- **x86_64 使用改过的 `modernc.org/libc` 副本**，在构建时生成：该模块在这里用的系统调用会让 Android 结束 App。arm64 只有较新的调用，直接使用原模块。
- **32 位设备**没有对应的库，含有它的 App 不会提供给这些设备。
- 其中所有内容的许可就是 Core 的列表，在安装包中为 `engine-licenses.txt`；列表里缺少某个模块时脚本会停止。

## 属于谁

同一时间只打开一个引擎，属于已登录 App 的人；数据在 `noBackupFilesDir/engine` 中，每人一个文件夹，不进入备份，也不会转移到其他设备。

- **页面只能从它所属的人的引擎得到回答。** 登录未完成、无法确定是谁、正在退出登录，或页面使用自己的会话时，都没有引擎：404。
- **换人登录**：先删除前一个人的副本，再打开新的引擎。其中哪个服务器上都没有的内容会留下，别人看不到，直到本人回来。这包括没有发送的内容、服务器上已经没有的空间的副本（Core 保留 30 天），以及放在副本旁边的文件。
- **退出登录**时先删除副本，然后才结束登录，有没有网络都一样。未发送的内容如何处理，见[下文](#有未发送内容时退出登录)。
- **App 记着谁有文件夹**，直到全部删除为止；退出时有文件无法删除也一样：每次启动，以及每次换人时，都会再试。
- **退出中途被结束时**，App 在下次启动时、打开账户的页面之前继续处理（`GoingOn`）：第二个窗口或点开的通知也要等。如果 App 启动后在“此设备”的位置，就等到打开账户的位置时再处理。它不带发送再问一次引擎：本人已经放弃未发送的内容时用 `discard`，否则不带选择。不会丢失本人没有看过的内容，就完成退出；否则取消这次退出，这个人仍是登录状态，内容都在。
- **不知道时不下结论**：密钥库没有回应、文件损坏，或服务器还没有说明是谁时，什么都不删除。
- **服务器结束登录**：它对副本的说明（`copies`、`remove`）与这次结束一起保存，并交给引擎，只由引擎处理。服务器不认识的令牌不说明任何事，也不因此删除内容。

## 此设备上的页面

Core 还有第二个引擎，用于不属于任何账户的页面（`client/phone/local.go`；`api.md` 的“A phone without an account”）。App 在 `filesDir/pages` 中打开它，从不放在账户的文件夹里；打开后一直到 App 结束（`LocalKeeper`）。它不知道服务器、令牌和任何人，账户发生的任何事都不影响它。

- **只有本人能让它出现**：第一次 `places.open` 才建立文件夹。在那之前，账户的页面从 `/device/local/api` 得到 404，也不写入任何内容。是否已有这样的页面，直接看文件夹，所以从备份恢复后也正确。
- **在自己的位置中**，页面读取 `/device/api`，用 `engine.request` 写入，与账户的页面使用自己的引擎相同。
- **账户的页面**在 `/device/local/api` 下读取同样的页面，用于复制；只能写入一项：`PUT /device/local/api/handover/{account}`。原来的页面会保留。
- **离开 App 时暂停它**，不论显示哪个位置：输入的内容会写进页面的文件，供手机备份。账户的页面读取之前也会这样做。
- 打不开时，下次用到会再试；内容由[更新版本的 App](#由更新版本的-app-保存) 保存时除外。

## 由更新版本的 App 保存

引擎打开时会转换旧版本 App 留下的内容。更新版本保存的内容则保持原样，并回答 `newer`：见 Core 的 `docs/design/apps.md`“Files of another version of the app”。
App 不会再试，因为换了版本就是另一个进程；无论用户同意了什么，也不会删除任何内容。只有在没有页面能够说明时，App 才在页面上方说明“此设备上的内容由更新版本的应用保存。请更新应用后再打开。”，只有“关闭”（`Newer`、`Shell.sayNewer`）。

- **账户的内容**：每次启动说明一次。页面继续使用服务器，但没有保留在这里的内容。
- **退出登录**以 `newer` 拒绝，不论 `changes` 是什么，带 `everything: true` 也一样；账户能打开、但其中有一项未发送的更改来自更新版本时也是如此。页面随后提供 `changes: 'leave'`：登录照常结束，引擎关闭但不会被询问，它的文件夹保留。更新之后，用这个账户登录的人会重新看到这些内容。在那之前，设备上不会留下“应当删除”的记录。
- **上次启动时已经开始的退出登录**，如果现在得到 `newer`，就不再重试：删除那条记录，保留文件夹。
- **此设备上的页面**：`places.open` 以 `newer` 拒绝，由提出请求的页面说明。不是由页面提出时才由 App 说明：点按了通知，或 App 从这里启动。后一种情况会转到账户的位置，因为只有那里能显示内容，以后也从那里启动。更新之后，要打开时这些页面都在。账户的页面不会主动得到说明：它只是找不到此设备上的页面。
- **单个较新格式的页面**可以阅读，但从不写入。App 自己不打开任何页面文件，全部经过引擎，写入时引擎回答 409。`engine/bind/format_test.go` 用 Core 自己的用例（`engine/page/testdata/formats.json`）检查这一点；`core.json` 所指的 Core 有这些用例后才会运行。

## 随 App 和网络变化

- **离开 App 时立刻暂停引擎。** 大约 10 秒后 Android 会停住 App；正在写入的一步在恢复后继续。回到前台时会询问服务器。暂停期间也能阅读保留的内容。
- **先说明网络是否计费，再说明网络已恢复**（`NetworkWatch`）；网络稍后才真正连上互联网时也一样，例如通过酒店的登录页之后。在计费网络上，引擎会让空间的首次复制等待。
- **引擎的请求由 App 发出**，使用系统自己的网络代码，因此代理、系统证书和 `network_security_config.xml` 中的规则都有效。不带 Cookie，不跟随重定向，不写入磁盘。中断的回答是错误，从不当作结束。
- **令牌**来自 App 唯一的登录，在负责向服务器询问登录事项的同一线程上取得，只在内存中交给引擎。

## 页面的请求

| 有引擎时列出 | 作用 |
|---|---|
| `copies.list` | `[{space, state, unsent}]` |
| `copies.set` `{space, keep, sure?}` | 记录之后就回答，不等副本完成。副本可能是某处更改的最后一份、又没有说明 `sure` 时为 `unsent`；设备空间不足以保留副本时为 `disk_full` |
| `copies.export` `{space}` | 把一个空间中未发送的内容保存为文件，不删除任何内容。关闭窗口时为 `canceled` |
| `engine.request` `{method, path, headers, body}` | `/device/api/` 下的写入，按引擎给出的原样回答 `{status, headers, body}` |
| `account.signOut.export` | 只是列出：`account.signOut` 接受 `changes: 'export'` |
| `account.signOut.everything` | 只是列出：`account.signOut` 在 `changes: 'discard'` 之外接受 `everything: true` |
| `account.signOut.leave` | 只是列出：`account.signOut` 接受 `changes: 'leave'` |
| 事件 `copies.changed` `{space, state}` | 每个有变化的空间一条；已不存在的为 `removed` |
| `shell.info` 的 `engine` | 引擎所属的 Core 提交 |

`GET /device/api/…` 由 `Carrier` 以流的形式回答。不作为页面或在框架中给出，请求表明来自其他网站时也不回答。`GET` 和 `HEAD` 以外的方法在这里被拒绝，405：写入要经过桥接。网页视图会自己跳到 `Range` 的开头，所以 `Engine.Part` 表示已经跳过，并原样给出引擎的那一部分。**把 300 到 399 的回答交给网页视图会使 Android 结束 App**，所以这类回答改为 502。

## 写入

- **只有 App 自己地址的主框架**能使用桥接的这个调用，而且只接受 `/device/api/` 下的路径和用于写入的方法。
- **分块传送。** `bridge.js` 把正文变成字节，先发出调用，再以每条 45,000 字节的消息发送。App 一次只拼接一个正文；页面在它之后发送下一个的各块，不等回答。很长的回答也分段返回。
- **上限：** 一个正文 16 MiB，传送中的全部内容 32 MiB，同时 32 个请求；超过时为 `denied` 或 `failed`。Core 自己对页面的限制更低，它的回答（413）会原样返回。
- **有了回答，就表示已写入磁盘。** 如果 App 在此之前被结束，网页得不到回答，空间中的页面是完整的旧内容或完整的新内容。
- **日期**：新页面名称和 `created` 中的日期是设备的日期。页面会发送与 UTC 的时差（`tz`），引擎据此计算。Go 自己的本地时间在 Android 上是 UTC，这些地方都不使用它。保存的文件的名称在 Kotlin 中按设备时区生成。

## 有未发送内容时退出登录

| `changes` | 结果 |
|---|---|
| 没有，或 `send` | 引擎发送能发送的内容。仍有剩余时为 `unsent`，一切保持原样。现在无法发送时，引擎只说明这一点（`offline`、`paused`），所以 App 会不带发送再问一次 |
| `export` | 先保存文件，再删除副本。没有保存就关闭窗口：`canceled`，一切保持原样。期间不能写入 |
| `discard` | 放弃本人看过的内容。如果还有别的内容未发送，则为 `unsent`：什么都不删除，引擎保持打开，这个人仍是登录状态，页面用最新的清单再问一次。App 不会自己再试 |
| `discard` 并带 `everything: true` | 来自被告知“无法显示任何内容”的人。数据库损坏的账户也会删除，但由[更新版本的 App](#由更新版本的-app-保存) 保存的不会。只用于这一次调用：磁盘上不记录有过这个要求 |
| `leave` | 全部保留在设备上，供再次用这个账户登录的人使用。页面只在得到 `newer` 之后提供 |

引擎出错（`failed`、`disk_full`）时，以 `failed` 拒绝退出；已知有未发送的内容，或无法得知有没有时，以 `unsent` 拒绝。这时只有 `discard` 能继续，而且除了 `unsent` 和 `newer`，引擎回答什么都让人退出：App 关闭引擎，不经过它再试一次，现在无法删除的，以后每次启动时再试。这些重试都是 `discard`，所以不会删除本人没有看过的内容；留下的内容别人看不到，直到本人再次登录。App 读不出当前是谁登录（例如密钥库没有响应）、又没有打开的引擎时也一样：为 `unsent`，除非这台设备上没有任何人的内容。这种情况下 `discard` 留下的内容会保留，但不可见，因为无法得知它属于谁。

- **一个压缩包**，`<空间> <日期> <时间>.zip`，通过系统自己的保存窗口（`ACTION_CREATE_DOCUMENT`）保存，每个空间一个文件夹。没有采用让人选择文件夹的方式：Android 不允许选择“下载”文件夹本身，许多云服务也不提供。
- **删除之前先检查：** App 读回压缩包，与写入的内容比较。不一致，或系统表明该文件未能真正写入存放的位置时，删除该文件，并拒绝退出。
- **Android 可能在系统窗口打开期间收回 App 的窗口。** 取代它的新窗口会得到结果，并在退出完成后清除页面保存的内容。
- **引擎在删除时写出的内容**（在压缩包之后才出现的）留在 `noBackupFilesDir/engine-files/left`。App 每次回到前台都会显示消息，提供保存，直到保存为止。当时使用 App 的人都会看到这条消息。

## 日志

`adb logcat -s PetalBookEngine`。内容是 Core 的警告和错误：固定的句子、标识和错误的种类，没有标题、路径、地址或令牌（`engine/bind/log.go`）。

## 测试

```sh
cd engine && GOWORK=off go test -race ./bind     # 先运行 scripts/engine.sh，由它取得 Core
```

App 一侧的测试在 `EngineKeeperTest`、`LocalKeeperTest`、`CallTest`、`SigningOutTest` 和 `EngineRequestTest` 中，页面一侧的在 `tools/unit/writes.test.mjs` 中；在模拟器上试过的内容见 [`checks.zh-CN.md`](checks.zh-CN.md#引擎)。
