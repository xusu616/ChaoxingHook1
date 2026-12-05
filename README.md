# ChaoxingHook — Modern Xposed API 102

本分支将模块迁移到 `io.github.libxposed:api:102.0.0`。模块元数据 `module.prop` 声明 `minApiVersion=102` 和 `targetApiVersion=102`，最低框架 API 为 **102**；兼容范围以模块声明和框架实际支持为准。使用支持现代 API 102 的 Xposed 框架，启用模块并选择 `com.chaoxing.mobile`，然后重新启动学习通。

迁移保留现有 Java 功能，新增 Kotlin 模块入口及回调适配层。入口在最终宿主 ClassLoader 就绪时注册 Hook；Application.attach 后保存宿主 Context。模块关闭热重载，更新后需重新启动宿主。

`6.0.0-api102.6` 为预发布版本，versionCode 为 8。新增默认关闭的二维码诊断开关、教师二维码刷新观察和三套主题共用的研究记录弹窗，更新启动图标，并为 Debug 包增加独立包名与诊断 Provider。教师网页读取工具的用法见 [二维码 CLI](scripts/TEACHER_QR_CLI.md)。新增功能尚未完成在线活动验证，具体使用方式及校验边界见 [签到校验适配](kb/SIGN_VERIFICATION.md)。历史实测范围见 [随地大小签适配评估](kb/SIGNFAKER_ASSESSMENT.md)。

APK 沿用本 fork 的独立签名，支持覆盖此前 API 102 发布版本。证书 SHA-256 为 `4e8966f3c5108586d49a21a6c72c9065f76c261e07603357deda9be4cfa760fa`。上游签名与本 fork 不同。Release 包名为 `com.fredoseep.chaoxinghook`，Debug 包名为 `com.fredoseep.chaoxinghook.debug`，两版可以并存，配置与诊断报告分别保存。Debug 版需在 Xposed 管理器中单独启用并选择作用域。

构建需要 JDK 17+、Android SDK 37.0 和本机 `local.properties` 中的 `sdk.dir`。沿用原有 AGP、Kotlin 和 Gradle 版本；Gradle 9.5.0 改用官方源并校验 SHA-256。高德密钥仍由不入库的 `local.properties` 提供，缺少密钥时地图功能不可用。

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest
```

Release 构建产物默认未签名。本机发布密钥和密码保存在不入库的 `.signing/`，请备份该目录，后续升级复用同一密钥。

```powershell
apksigner sign --ks .signing/chaoxinghook-api102.jks --ks-key-alias chaoxinghook-api102 --ks-pass file:.signing/password.txt --out chaoxinghook-6.0.0-api102.6.apk app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs chaoxinghook-6.0.0-api102.6.apk
```

普通布局容器不绑定点击操作；Material 3 的动作／地图入口和普通地图页操作通过按钮触发。Nuke 外层的果冻按压、MIUIX 原生点击涟漪按要求保留。

作用域列表额外声明随地大小签修改版 `io.github.rd227.chaoxingsignfaker` 和原版 `org.aquamarine5.brainspark.chaoxingsignfaker`，由用户在 Xposed 管理器选择。实验开关、实际验证状态和适配范围见 [随地大小签适配评估](kb/SIGNFAKER_ASSESSMENT.md)。

下面保留上游功能说明。

---

免责声明 / Disclaimer
中文
本软件仅供技术学习与交流使用。使用者须自行确保其使用行为符合所在国家和地区的法律法规。
因使用本软件产生的一切法律纠纷、经济损失及其他后果，由使用者自行承担全部责任，与本软件开发者无关。
开发者不对使用者的任何行为提供担保或背书，亦不对使用者的使用方式承担任何直接或间接责任。
下载、安装或使用本软件即视为已阅读并同意本声明全部内容。如不同意，请立即卸载并删除本软件。
中华人民共和国用户特别提示
根据《中华人民共和国刑法》《中华人民共和国治安管理处罚法》《中华人民共和国网络安全法》等相关法律法规：

伪造位置信息用于欺诈可能构成诈骗罪（刑法第266条）
干扰企事业单位考勤管理系统可能构成破坏计算机信息系统罪（刑法第286条）
利用虚假定位逃避监管或干扰公共服务可能面临行政处罚或刑事追诉
伪造运动数据以获取不正当利益可能构成不当得利或违反平台服务协议
请务必在合法合规的前提下使用本软件。

中文文档：完整功能清单/hook 点/配置/调试说明见 `kb/` 目录（入口 `kb/README.md`，主文档 `kb/MODULE_NOTES.md`）。

随地大小签实验适配：在 Xposed 作用域勾选修改版或原版，模块设置中可开启 忽略账号勾选。进入随地大小签后仍由原签到按钮触发，使用应用已保存的账号会话，不需要学习通逐个登录。手势自动取码 限定已核对的原版 1.20.1 和修改版 1.20.19 APK，真实校验通过后仍需点击签到；失败时保留手动输入。Hook 状态与日志 可切换目标应用查看匹配与触发证据。2026-12-02 实测原版自动取码和真实校验通过；修改版能取码并通过校验，但本人提交仍出现环境异常，批量签到结果尚未验证。模块更新不会更新随地大小签应用本体，修改版协议兼容问题的完整原因尚未确认。实现边界见 `kb/SIGNFAKER_ASSESSMENT.md`。


This is a lightweight enhancement module for the Chaoxing (Xuexitong) application based on the Xposed/LSPosed framework. It is designed to provide a cleaner, more efficient learning environment by removing intrusive advertisements and optimizing the layout for productivity.


!Only for root user sadge. I've tried lspatch and sandbox both failed. If you have a better idea please leave a message.

Key Features
Bypass Splash Advertisements: Suppresses launch-screen ads by intercepting SplashViewModel and PromotionView logic, significantly reducing application startup time.

Remove Home Page Banners: Hides the scrolling advertisement banners in the home page header to focus on core functional areas.

Disable Recommended Feeds: Blocks the infinite "Recommended" post stream at the bottom of the home page, which often includes distracting social-media-style content.

Expand Recent Records: Overrides the hardcoded limit of "Recently Used" items, increasing the visible count from 3 up to 15 to facilitate faster access to frequent resources.

Remove ads in the message page

Support single device multi-account-signin. You can simply change a singlular char at the fingerprint key in the config file to make it different. Just keep the base64 formatt.

！！！！！！！！！！！！！！！！！！！！！

How to do the spoof location check in?
Since v1.0 there is a full in-app settings UI (launch the module's "ChaoxingHook 设置" from the launcher): location modify / coordinate triangulation / name & address spoof / random fingerprint / exam risk bypass / copy unlock / exam screenshot replace. Changes save instantly to the config file (root required).

Manual file editing still works. The module dynamically reads your desired coordinates from a local text file.

Open your Android file manager.

Navigate to the app's private external directory:
/storage/emulated/0/Android/data/com.chaoxing.mobile/files/

Once you have sent a checkin request, there should be a config file named as chaoxing_loc.txt .

Open the file and enter your target coordinates in the latitude,longitude format. (English comma only!!)
Config the specified switch.
Name and address keys can be shown on the teachers' side . You can use front end syntax to set their appearance but with certain limitation.



Save the file. The module will automatically read this file the next time you initiate a sign-in.

To Disable the Feature:
If you want to use your real location temporarily, simply change the text file content to -1,-1. The module will let the original request pass through untouched.

⚠️ Important Caveat: Map vs. Text Address
Please be aware of how the server handles this specific request:
If the sign-in initiator (e.g., your teacher) clicks into your specific sign-in details, the pinned location on the map will show your modified (fake) coordinates, but the text-based address displayed below it will still show your REAL address (derived from IP or underlying base stations).

So remember to change the address string when you spoof the location


Deep UI Cleanup: Automatically hides empty containers and specific title headers (such as the "Recommended" section) to ensure a seamless, native-looking interface.

🛑 Disclaimer
For Educational and Research Purposes Only. This module and its source code are provided strictly for learning about Android WebView request interception, HttpURLConnection proxying, and reverse engineering concepts. Please do not use this tool for illegal purposes, academic misconduct, or to violate the terms of service of any application. The author assumes no responsibility for any consequences arising from the use of this code.


