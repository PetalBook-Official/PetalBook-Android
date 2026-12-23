# 检查过的内容

[English](checks.md)

在软件绘图的模拟器上，用 Core 的示例数据和 `core.json` 所写的 Core 提交检查。没有在真实手机上试过，也没有测过时间。

**手机**：411 × 914 dp。未另外注明的，都是 Android 17（API 37.2）和 WebView 149。

| 内容 | 结果 |
|---|---|
| 首页、深色、文档 | 页面占满窗口。页面得知上下各有 24 px；首页显示底部栏时，`insets.bottom` 为 80 |
| 键盘 | 可视区域从 914 变为 578 px，编辑栏紧贴键盘上方，`insets.bottom` 为 0。收起后恢复原样 |
| 旋转、展开（841 × 701 dp）、很矮的窗口（411 × 381 dp）、改变显示密度、更大的文字、另一种语言、深浅色 | 每次都是同一个页面、窗口和进程 |
| 接上和拔掉键盘、鼠标（由系统的 `uinput` 模拟） | 同一个页面 |
| 分屏，下方是系统设置 | 同一个页面，411 × 452 dp |
| 从文档、“我的”、搜索、新建面板返回 | 每次一步。键盘打开时，第一次返回只收起键盘，第二次才关闭面板 |
| 在首页返回 | App 退到后台 |
| `nav.back.state`，由检查脚本代替页面发送 | 为“是”时，`nav.back` 事件到达一次；为“否”时，系统离开 App |
| 没有网络时启动 | 界面能打开，并说明无法连接 |
| 页面进程结束 | 页面在原地址重新打开 |
| App 不在前台时系统换了深浅色 | 启动的第一个画面就是新的颜色，两个方向都是 |
| 用框架、对象、表单打开 `/api` | 不显示。用 POST 提交的表单会得到被拒绝的页面，App 随即重新打开自己的页面 |
| 在页面的位置打开其他网站 | 在浏览器中打开，页面不变 |
| 内容有误的调用、未知的调用 | `denied`、`unsupported` |
| 图标：圆形、主题图标、深色主题图标 | 与设计文件一致 |

**已知**：窗口宽度或显示密度改变时，正文的位置会移动一点。这是 Core 的问题，正在那边修复。

## 重做检查

```sh
tools/dev-server/certs.sh                    # 只供这台电脑使用的证书机构
npm run dev:mock:accounts -- --port 21510    # 在 Core 的 web 文件夹里运行：示例数据
node tools/dev-server/server.mjs 21500 21510
scripts/dev-server.sh 21500 tools/dev-server/certs/authority.crt   # 然后构建并安装调试版
adb reverse tcp:21500 tcp:21500
OUT=<仓库以外的文件夹> node tools/checks/first.mjs phone
```

`first.mjs` 会登录，其余的接着它做：`changes.mjs`、`plugged.mjs`、`back.mjs`、`starts.mjs`、`safe.mjs` 和 `split.sh`。需要
Node.js、`adb` 和一台设备；要用别的端口，设置 `DEVTOOLS_PORT` 和 `SERVER_PORT`。结果写入 `results.jsonl`，与截图放在一起。
`scripts/dev-server.sh off` 让之后的调试版不再连接这台电脑。
