# 随地大小签适配评估

评估日期：2026-12-02。结论是能够复用现有逐账号签到流程，实现可选的忽略勾选批量提交；服务端是否登记成功必须逐账号判断。

## 当前完成范围

模块作用域列表已加入以下两个包名，用户可在 Xposed 管理器分别选择：

- 修改版：`io.github.rd227.chaoxingsignfaker`
- 原版：`org.aquamarine5.brainspark.chaoxingsignfaker`

保留 `staticScope=true`，限定声明的目标应用。现代 Xposed 的作用域文件和该属性含义见 [LSPosed 官方说明](https://github.com/LSPosed/LSPosed/wiki/Develop-Xposed-Modules-Using-Modern-Xposed-API)。声明包名不会修改用户当前在框架中的勾选。

本次增加作用域元数据和源码评估。`ModuleEntry` 当前仍只为 `com.chaoxing.mobile` 安装业务 Hook，随地大小签尚未安装 Hook，也没有批量签到开关。没有执行其他账号的签到。

## 分析依据

修改版源码：`xusu616/ChaoxingSignFaker`，提交 `e101174532764af6e65f39e1372a1c602913354f`。其 [README](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/README.md) 和 [构建配置](https://github.com/xusu616/ChaoxingSignFaker/blob/e101174532764af6e65f39e1372a1c602913354f/app/build.gradle#L57) 确认独立包名；手机已安装修改版版本为 1.20.19，仅检查了包名和版本元数据。

原版参考提交：`46fff9ef76c7263b415f70ce301fe67cf13aa91d`。[账号选择组件](https://github.com/aquamarine5/ChaoxingSignFaker/blob/46fff9ef76c7263b415f70ce301fe67cf13aa91d/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/components/OtherUserSelectorComponent.kt#L139) 和 [批量处理器](https://github.com/aquamarine5/ChaoxingSignFaker/blob/46fff9ef76c7263b415f70ce301fe67cf13aa91d/app/src/main/java/org/aquamarine5/brainspark/chaoxingsignfaker/signer/ChaoxingSignHandler.kt#L338) 保持相同的选择列表及逐账号调用模式。此次结论来自源码，尚未验证安装包中混淆后的候选方法。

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
