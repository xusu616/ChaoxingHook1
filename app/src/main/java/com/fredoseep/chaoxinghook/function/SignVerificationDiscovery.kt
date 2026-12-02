package com.fredoseep.chaoxinghook.function

import com.fredoseep.chaoxinghook.xposed.HookRuntime
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Modifier

/** 字符串只定位真实的扫描、校验和结果入口，观察器不读取参数或改写结果。 */
object SignVerificationDiscovery {
    private val installed = mutableSetOf<String>()
    private val clues = mapOf(
        "二维码校验方法观察" to listOf("SIGNIN:", "二维码已过期", "签到失败，请重新扫描。"),
        "人脸校验方法观察" to listOf("/pptSign/check-face-result", "faceEnc", "checkFace_"),
        "签到码校验方法观察" to listOf("/widget/sign/pcStuSignController/checkSignCode"),
    )

    fun observe(bridge: DexKitBridge, loader: ClassLoader) {
        for ((feature, strings) in clues) {
            val found = linkedSetOf<String>()
            for (clue in strings) {
                val matches = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().usingStrings(clue)))
                for (data in matches) {
                    if (data.methodName in setOf("<init>", "<clinit>") || Modifier.isAbstract(data.modifiers)) continue
                    if (data.className.startsWith("com.fredoseep.chaoxinghook.")) continue
                    found.add(data.descriptor)
                    val key = "$feature|${data.descriptor}"
                    if (key in installed) continue
                    try {
                        val method = data.getMethodInstance(loader)
                        val target = HookDiagnostics.signature(method)
                        HookDiagnostics.record(feature, target, "FOUND", "已匹配校验常量；需要进入对应页面确认调用")
                        HookRuntime.hookMethod(method, object : ModernHookCallback() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                HookDiagnostics.invoked(feature, target)
                            }
                        })
                        installed.add(key)
                        HookDiagnostics.record(feature, target, "INSTALLED", "只观察调用阶段；实际校验和签到结果由服务器确认")
                    } catch (error: Throwable) {
                        HookDiagnostics.record(feature, data.descriptor, "FAILED", error.javaClass.simpleName)
                    }
                }
            }
            if (found.isEmpty()) HookDiagnostics.record(feature, "DEX 常量查找", "UNSUPPORTED", "当前 DEX 未找到候选；可进入对应页面后重新查找")
        }
    }
}
