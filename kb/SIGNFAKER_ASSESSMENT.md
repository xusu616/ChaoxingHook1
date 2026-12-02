# 随地大小签适配评估

评估日期：2026-12-02。结论是能够复用现有逐账号签到流程，实现可选的忽略勾选批量提交；服务端是否登记成功必须逐账号判断。

## 当前完成范围

模块作用域列表已加入以下两个包名，用户可在 Xposed 管理器分别选择：

- 修改版：`io.github.rd227.chaoxingsignfaker`
- 原版：`org.aquamarine5.brainspark.chaoxingsignfaker`

保留 `staticScope=true`，限定声明的目标应用。现代 Xposed 的作用域文件和该属性含义见 [LSPosed 官方说明](https://github.com/LSPosed/LSPosed/wiki/Develop-Xposed-Modules-Using-Modern-Xposed-API)。声明包名不会修改用户当前在框架中的勾选。

模块为两个随地大小签包提供独立适配器，以及默认关闭的 忽略账号勾选 和 手势自动取码。Hook 状态与日志 页面可选择学习通、修改版或原版，各自报告和重扫请求分开保存。6.0.0-api102.3 的 Release 构建、48 项本地单元测试通过，Release Lint 为 0 错误、44 条警告；沿用原模块发布证书。设备已用同证书覆盖安装前一版相同功能的诊断构建，没有代用户执行其他账号的签到。

设备验证已经明确：两款应用的本人手动签到正常。原版 1.20.1-stable-261130 的页面监听器、手势页面请求和真实校验均已实际触发，用户确认自动取码可用。修改版 1.20.19 也能取码并通过真实校验，但仅开启自动取码、只选择本人时提交仍提示 签到环境异常，请重新进入签到页，因此不能归因于批量勾选。两款应用的全账号批量提交结果均尚未验证。

原版取码失败的原因是模块错误拒绝客户端合法的 `data-xxt.aichaoxing.com` 路由，最新代码已接受该明确主机，继续严格校验 HTTPS 和接口路径。修改版的旧 CookieJar 只返回登录 Cookie，忽略已保存的网页 Cookie；最新代码按同一 CookieJar、同一签到主机在内存中合并服务器返回的网页 Cookie，同名值采用最后的响应，空响应不会丢失旧网页状态，重新登录会使旧网页状态失效。设备报告确认网页 Cookie 已接收并合并，但提交异常仍存在，说明该缺陷并非全部原因。仅在 手势自动取码 开启时补入网页 Cookie，原始提交方法、参数和结果解析保留。

修改版保留较旧的 GET 提交方式；原版使用表单 POST、页面 Referer 和新的签到路由。模块本轮没有移植这些协议差异，尚无证据能确认其中哪一项导致提交异常。模块覆盖更新不会升级修改版应用本体；暂拟的 POST 转换因缺少完整根因证据已移除。修改版可关闭 手势自动取码 后继续使用已验证的本人手动签到流程。

批量入口通过两个界面字符串和十参数列表签名唯一匹配，缓存代码签名并核对 APK 指纹；点击时创建宿主类型的临时选择列表，只替换本次筛选参数。本人选择和页面持有的勾选状态保留，原页面继续跳过已经成功的账号并生成原序的可空会话列表。若匹配不唯一、配置不可读或签名不兼容，则显示原因并继续原有流程。

手势字段映射限定已检查的修改版 1.20.19 APK，SHA-256 为 `d006382620bec82f92f6d1790de5edc00a3135b07cd08aa618daa33f9339ef61`，以及原版 1.20.1-stable-261130 APK，SHA-256 为 `99f1c791e65dc89abb8c5df2579653240ed0538fce5ff5e8b4802381c70c5885`。其他 APK 保留手动输入，批量 DEX 查找独立执行。原版通过 `wi` 手势监听器捕获页面，并对已核对的 `t5.invoke` 调用者去优化；旧签到活动继续原客户端处理。原版 `qt4` 列表由 `as4.b` 空不可变向量构造，不依赖原页面的 Snapshot 状态记录。

进入新版活动的手势页面后，通过该页面已有 requester 请求 `/newsign/gesture`，只读取 `id=code` 的真实输入域，再请求原客户端的 `checkSignCode` 接口；只有返回 `result=1` 才设置原页面文本和验证状态。此过程不提交签到，用户仍须点击原签到按钮。诊断按阶段记录 HTTP 状态、响应是否仍在允许的接口、输入域是否有效，以及网页会话是否接收和合并。

网络请求在后台执行，返回时核对前台 Activity、手势 View、页面状态和最新开关。页面退出、已有手动输入或开关关闭会取消本次填入。日志和报告不包含账号、Cookie、手势或响应内容；异常仅记录类型和固定恢复说明。学习通原有自动签到实现保留，本轮没有增加跨应用自动触发联动。

## 分析依据

修改版源码：`xusu616/ChaoxingSignFaker`，提交 `e101174532764af6e65f39e1372a1c602913354f`。其 [README](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/README.md) 和 [构建配置](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/build.gradle#L57) 确认独立包名；手机已安装修改版版本为 1.20.19，仅检查了包名和版本元数据。

原版参考提交：`46fff9ef76c7263b415f70ce301fe67cf13aa91d`。[账号选择组件](https://github.com/aquamarine5/ChaoxingSignFaker/blob/46fff9ef76c7263b415f70ce301fe67cf13aa91d/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/components/OtherUserSelectorComponent.kt#L139) 和 [批量处理器](https://github.com/aquamarine5/ChaoxingSignFaker/blob/46fff9ef76c7263b415f70ce301fe67cf13aa91d/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingSignHandler.kt#L338) 保持相同的选择列表及逐账号调用模式。修改版安装包已核对 `hw5#n` 批量筛选、`gv1` 手势分支、`me0` 处理器和 `sv1` 其他账号回调；原版已匹配 `ea6#n` 批量入口并实测触发 `wi` 手势监听器，批量提交结果仍待验证。

原版的 [ChaoxingSignRoute](https://github.com/aquamarine5/ChaoxingSignFaker/blob/46fff9ef76c7263b415f70ce301fe67cf13aa91d/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/api/ChaoxingSignRoute.kt) 声明两个签到主机和路由逻辑，[ChaoxingHttpCookieJar](https://github.com/aquamarine5/ChaoxingSignFaker/blob/46fff9ef76c7263b415f70ce301fe67cf13aa91d/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/api/ChaoxingHttpCookieJar.kt) 合并登录和网页 Cookie。修改版 [ChaoxingHttpRequester](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/api/ChaoxingHttpRequester.kt) 的匿名 CookieJar 对学习通主机只返回登录 Cookie。反编译已核对修改版 `tr0` 的 `e/k` 接口、`ev#b(j74)` 网络桥接、`i32#b(tr0,k32,w02)` 响应接收和 `sr0.a` Cookie 名称字段；适配不读取任意堆对象。

## 可以复用的入口

| 源码位置 | 已确认的行为 | 适配意义 |
| --- | --- | --- |
| `OtherUserSelectorComponent.kt:629` | 从本地其他账号列表排除当前账号，加载展示列表 | 可作为批次目标的来源，包含已有账号会话 |
| `OtherUserSelectorComponent.kt:681` | 未选择任何账号时直接返回 | 忽略勾选模式必须在此检查之前影响本次目标选择 |
| `OtherUserSelectorComponent.kt:697` | 未勾选或本页已经成功的账号转换成 `null` | 应在转换前生成目标列表，保留已成功账号的跳过逻辑 |
| `ChaoxingSignHandler.kt:327` | `startSigning` 接收完整长度的可空会话列表 | 可复用业务流程，空项由处理器跳过 |
| `ChaoxingHttpRequesterPool.kt:48` | 根据每个账号加载独立的请求会话 | 每个人仍需各自有效的登录会话 |
| `GestureSignScreen.kt:464` | 为其他账号创建 signer 并调用原有签到逻辑 | 保留活动检查、验证码处理和原有结果反馈 |

上述位置对应修改版的 [账号选择组件](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/components/OtherUserSelectorComponent.kt#L608)、[批量处理器](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingSignHandler.kt#L327)、[会话池](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/api/ChaoxingHttpRequesterPool.kt#L48) 和 [手势签到页面](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/screen/GestureSignScreen.kt#L464)。

关键不变量：账号列表、勾选状态、结果行和重试索引必须保持相同排序；本人占第 0 项，其他账号结果使用 `index + 1`。不能把传入的可空列表简单压缩，也不能在处理器入口临时塞入未创建状态行的账号。

## 实际完成与客户端显示

客户端已有真实签到请求：[ChaoxingGestureSigner.sign](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingGestureSigner.kt#L65) 携带活动标识、该账号身份、手势参数和会话发往学习通。批量 Hook 可以让更多已保存账号走这个请求流程。

[checkSignResult](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingSigner.kt#L349) 有以下语义：

- 响应 `success`：返回 `false`，表示本次不再需要验证码。
- 响应以 `validate` 开头：返回 `true`，表示还要处理验证码。
- 已签到、活动结束、二维码过期、位置不符等：抛出相应异常。

所以不能把 `sign()` 返回值直接当作成功布尔值，更不能强制返回成功来声称服务端完成。需要保留页面的验证码后续请求和完整结果解析。当前 [签到状态检查](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingSigner.kt#L157) 也处理了过期、已经签到和班级无权限。

[批量处理器的末项成功分支](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingSignHandler.kt#L433) 会在最后一个非空账号成功时调用 `onAllSigningFinished(true)`。之前账号可能已经失败，故该回调不能证明全员成功。批量结果应独立汇总为成功、已签到、失败、会话失效和待验证，并在教师端核对实际登记。

这里的全员应指本机已导入且适用于该活动的账号。只有一个人的登录会话、或只给界面返回成功，不能据此保证其他人的服务端记录改变。验证码、位置、人脸及活动有效期等条件是否满足，需要由原有流程和服务端分别确认。

## 建议实施方式

1. 增加默认关闭的忽略账号勾选开关。启用后在用户发起签到时生成本次目标快照，包含本机已保存的其他账号，保留已完成项的跳过逻辑；本人仍按原有状态判断。
2. 在选择阶段接入原有批量处理器，保持状态行与会话索引一致。不要把已被丢弃成 `null` 的账号靠猜测恢复，也不要长期改写用户保存的选择。
3. 逐账号使用原有 requester、活动检查、验证码后续流程与提交方法。保留现有节奏、失效会话提示及重试入口。
4. 为随地大小签单独安装适配器，并按包名隔离报告、设置和 Provider 调用权限。当前学习通的初始化与单份报告不能直接套用。
5. Release [开启了 R8 混淆](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/build.gradle#L104)，[保留规则](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/proguard-rules.pro) 未普遍保留 signer 和选择组件名称。若采用 Hook，应使用 DEX 字符串、参数结构与调用关系查找，并观察实际触发；Compose 局部函数、lambda 和内联代码不能假定总有独立方法。
6. 缓存已验证的目标，以目标 APK 指纹和规则版本失效。无法匹配时报告未适配并继续原有选择流程。

对于用户自己的修改版，直接在源码的目标选择阶段加入开关会比 Hook Compose 局部实现更易维护；若要求原版也支持，则仍需上述 DEX 适配。两种方案都可以复用原有真实请求，并且都不能保证服务端接受所有账号。
