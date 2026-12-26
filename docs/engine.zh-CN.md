# 引擎：保留在设备上的空间

[English](engine.md)

Core 的手机引擎（`client/phone`）把选定的空间保留在设备上，并与服务器保持同步，没有网络时也能阅读。App 以库的形式内置它，为已登录的人打开，并用它回答页面的 `/device/api/…`。页面与 App 之间说什么，由 Core 的约定决定（
[`apps.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/apps.md) §7、
[`server-spaces-offline.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/design/milestones/server-spaces-offline.md) §7，以及
[`api.md`](https://github.com/PetalBook-Official/PetalBook-Core/blob/main/docs/api.md) 的“Kept spaces on a phone”）。

**现状：只能阅读，而且只在调试版和测试版中**（`app/build.gradle.kts` 里的 `KEEPS_SPACES`）。正式版里既没有这个库，也不列出这些调用。因为还不能写入，Core 的界面把这个引擎当作没有，也不显示保留空间的开关；检查时直接按名称调用。

| 位置 | 内容 |
|---|---|
| `engine/bind` | 很薄的一层 Go，让 gomobile 能提供给 Kotlin：字符串、字节，以及只有一个词的错误 |
| `engine/emulator` | x86_64 的库另外需要的部分 |
| `scripts/engine.sh` | 全部构建到 `vendor/engine`，git 忽略该文件夹 |
| `Engine`、`GoEngine` | App 对引擎的要求，以及用这个库实现的版本 |
| `EngineKeeper` | 打开的是谁的引擎，页面能从中得到什么 |
| `EngineRequest`、`NetworkWatch` | 引擎发给服务器的请求，以及当前网络的情况 |

## 构建

```sh
scripts/engine.sh [含有该提交的 Core 克隆]
```

需要 git、Go，以及脚本中写明的 NDK（放在 `ANDROID_NDK_HOME` 或 `ANDROID_HOME`）。Core 用的是 `core.json` 中的提交，与界面相同；如果已有的库属于另一个提交，Gradle 构建会停止。修改 `core.json` 后，如果 Core 的模块有变化，在 `engine/` 里运行 `go mod tidy`。

相同的源码得到相同的字节，与在哪个文件夹构建无关：Go、NDK 和 gomobile 的绑定都固定了版本，路径和构建标识不写入。脚本会输出大小和 SHA-256。

| Core `66072cdc`，Go 1.27.5，NDK r28c | 在安装包中 | 压缩后，约等于下载增加的大小 |
|---|---|---|
| `arm64-v8a` | 24.0 MB（24,005,024 字节） | 9.3 MB |
| `x86_64`，用于模拟器，只在调试版中 | 26.0 MB（26,034,080 字节） | 10.1 MB |

- **16 KB 的内存页**：较新的设备使用。脚本会检查库，不符合时停止。
- **`madvdontneed=1`** 已编入。没有它时，Android 上的 Go 只把不再需要的内存做个标记，系统仍算作 App 占用。
- **x86_64 使用改过的 `modernc.org/libc` 副本**，在构建时生成：该模块在这里用的系统调用会让 Android 结束 App。arm64 只有较新的调用，直接使用原模块。
- **32 位设备**没有对应的库，含有它的 App 不会提供给这些设备。
- 其中所有内容的许可就是 Core 的列表，在安装包中为 `engine-licenses.txt`；列表里缺少某个模块时脚本会停止。

## 属于谁

同一时间只打开一个引擎，属于已登录 App 的人；数据在 `noBackupFilesDir/engine` 中，每人一个文件夹，不进入备份，也不会转移到其他设备。

- **页面只能从它所属的人的引擎得到回答。** 登录未完成、无法确定是谁、正在退出登录，或页面使用自己的会话时，都没有引擎：404。
- **换人登录**：先删除前一个人的副本，再打开新的引擎。其中哪个服务器上都没有的内容会留下，别人看不到，直到本人回来。还不能写入时也有这种内容：服务器上已经没有的空间的副本（Core 保留 30 天），以及放在副本旁边的文件。
- **退出登录**时先删除副本，然后才结束登录，有没有网络都一样。如果会丢失内容，就以 `unsent` 拒绝，一切保持原样，除非页面说明 `changes: 'discard'`。现在无法发送时，引擎只说明这一点（`offline`、`paused`），所以 App 会不带发送再问一次，有需要保留的副本时同样拒绝。引擎的其他故障不会阻止退出：退出继续进行，剩下的以后删除。
- **App 记着谁有文件夹**，直到全部删除为止；退出时有文件无法删除也一样：每次启动，以及每次换人时，都会再试。
- **退出中途被结束时**，App 在下次启动时继续，从提出退出的那一刻算起：服务器不回答时，引擎可能要等几秒。如果被拒绝，就收回这个记录。如果 App 在引擎拒绝之前就被结束，这个人会退出登录，哪个服务器上都没有的内容留下，别人看不到，除非本人已经放弃。
- **不知道时不下结论**：密钥库没有回应、文件损坏，或服务器还没有说明是谁时，什么都不删除。
- **服务器结束登录**：它对副本的说明（`copies`、`remove`）与这次结束一起保存，并交给引擎，只由引擎处理。服务器不认识的令牌不说明任何事，也不因此删除内容。

## 随 App 和网络变化

- **离开 App 时立刻暂停引擎。** 大约 10 秒后 Android 会停住 App；正在写入的一步在恢复后继续。回到前台时会询问服务器。暂停期间也能阅读保留的内容。
- **先说明网络是否计费，再说明网络已恢复**（`NetworkWatch`）；网络稍后才真正连上互联网时也一样，例如通过酒店的登录页之后。在计费网络上，引擎会让空间的首次复制等待。
- **引擎的请求由 App 发出**，使用系统自己的网络代码，因此代理、系统证书和 `network_security_config.xml` 中的规则都有效。不带 Cookie，不跟随重定向，不写入磁盘。中断的回答是错误，从不当作结束。
- **令牌**来自 App 唯一的登录，在负责向服务器询问登录事项的同一线程上取得，只在内存中交给引擎。

## 页面的请求

| 有引擎时列出 | 作用 |
|---|---|
| `copies.list` | `[{space, state, unsent}]` |
| `copies.set` `{space, keep, sure?}` | 记录之后就回答，不等副本完成。副本可能是某处更改的最后一份、又没有说明 `sure` 时为 `unsent` |
| 事件 `copies.changed` `{space, state}` | 每个有变化的空间一条；已不存在的为 `removed` |
| `shell.info` 的 `engine` | 引擎所属的 Core 提交 |

尚未列出：用于写入的 `engine.request`，以及各种导出。

`GET /device/api/…` 由 `Carrier` 以流的形式回答。不作为页面或在框架中给出，请求表明来自其他网站时也不回答。写入由引擎自己拒绝，403。网页视图会自己跳到 `Range` 的开头，所以 `Engine.Part` 表示已经跳过，并原样给出引擎的那一部分。**把 300 到 399 的回答交给网页视图会使 Android 结束 App**，所以这类回答改为 502。

## 日志

`adb logcat -s PetalBookEngine`。内容是 Core 的警告和错误：固定的句子、标识和错误的种类，没有标题、路径、地址或令牌（`engine/bind/log.go`）。

## 测试

```sh
cd engine && GOWORK=off go test -race ./bind     # 先运行 scripts/engine.sh，由它取得 Core
```

App 一侧的测试在 `EngineKeeperTest` 和 `EngineRequestTest` 中；在模拟器上试过的内容见 [`checks.zh-CN.md`](checks.zh-CN.md#引擎)。
