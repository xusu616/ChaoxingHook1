# PowerShell 读取教师二维码刷新

此工具从你已登录的学习通教师网页读取正常刷新响应中的 `enc`、`signCode`、活动 ID 和请求时间。它不计算令牌、不重放请求、不提交签到；只能读取已经有权打开的教师活动。关闭 Android 模块的二维码诊断开关不影响这个独立浏览器工具。

需要 Node.js 和带 CLI 的 `chrome-devtools-mcp`。本机已有 1.15.0 的 npm 缓存，脚本自动寻找；其他电脑可以先运行：

```powershell
npm install -g chrome-devtools-mcp@1.15.0
```

在当前 Chrome 打开 `chrome://inspect/#remote-debugging` 并开启调试。保持已经登录的教师课程页和签到二维码弹窗打开，首次连接时允许浏览器调试提示。此连接方式需要 Chrome 144 或以上。

从项目根目录运行：

```powershell
# 查看学习通网页编号，列表省略 URL 查询参数
.\scripts\Get-ChaoxingTeacherQr.ps1 -ListPages

# 单次读取：只有一个学习通网页时可省略 PageId
.\scripts\Get-ChaoxingTeacherQr.ps1 -PageId 1

# 持续观察：只有 enc/signCode 发生变化时输出，Ctrl+C 停止
.\scripts\Get-ChaoxingTeacherQr.ps1 -PageId 1 -Watch

# 输出每条新刷新响应，enc/signCode 没变化也输出
.\scripts\Get-ChaoxingTeacherQr.ps1 -PageId 1 -Watch -EveryResponse

# 可选：限定活动，保存为新 JSONL 文件。目录需事先存在
.\scripts\Get-ChaoxingTeacherQr.ps1 -PageId 1 -ActiveId '你的活动ID' -Watch -OutputPath .\work\teacher-qr.jsonl

# 停止本工具的独立调试连接，保留浏览器
.\scripts\Get-ChaoxingTeacherQr.ps1 -Stop
```

输出一行 JSON，字段为 `observedAt`、`requestId`、`activeId`、`requestTime`、`enc`、`signCode`。只有运行后新收到的成功响应会输出，不把历史记录当作当前二维码。`requestTime` 是页面发起请求的参数，不能当作服务器令牌生成时间；具体有效期仍由服务器决定。

观察循环每隔约 1 秒检查，CLI 调用也会花时间。默认 `-Watch` 只输出变化的二维码；添加 `-EveryResponse` 后输出所有新收到的成功刷新响应，包括值没变的响应，并按请求编号排序补齐两次检查之间收到的响应。指定 `OutputPath` 时也会保存这些响应。页面停止请求时不会重复输出旧数据，输出间隔随页面请求和读取耗时变化。

刷新接口的成功标志兼容数字 `result: 1` 和布尔 `result: true`。2026-12-03 的教师网页实际响应为数字 `1`；失败值及字符串形式不会当作成功响应。

默认仅输出到当前终端，不落盘、不输出 Cookie 或完整响应。指定 `OutputPath` 才保存原始字段，已有文件不会覆盖。项目内原始值请放在被 Git 忽略的 `work` 目录。

没有找到 CLI 时，可用 `-CliPath` 指定该包内的 `out/Default/gen/src/bin/chrome-devtools.js`。工具使用固定的独立 CLI 会话，不停止其他 MCP 会话。观察超时默认 30 秒，可传 `-TimeoutSeconds 60`；超时后检查弹窗仍在正常刷新，再重新运行。

也可直接使用包提供的官方命令：

```powershell
chrome-devtools start --autoConnect
chrome-devtools list_pages --output-format json
chrome-devtools list_network_requests 1 --resourceTypes xhr fetch --output-format json
chrome-devtools get_network_request 1 --reqid 123 --output-format json
```

最后一个原始命令会返回完整网络详情；日常读取建议使用上述封装，只输出需要的六个字段。
