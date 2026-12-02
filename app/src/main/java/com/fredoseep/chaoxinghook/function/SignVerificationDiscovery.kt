package com.fredoseep.chaoxinghook.function

import com.fredoseep.chaoxinghook.xposed.HookRuntime
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.FieldUsingType
import java.lang.reflect.Modifier

/** 字符串只定位真实的扫描、校验和结果入口，观察器不读取参数或改写结果。 */
object SignVerificationDiscovery {
    private val installed = mutableSetOf<String>()
    private val clues = mapOf(
        "二维码校验方法观察" to listOf("SIGNIN:", "二维码已过期", "签到失败，请重新扫描。"),
        "人脸校验方法观察" to listOf("/pptSign/check-face-result", "faceEnc", "checkFace_", "faceResult", "currentFaceId", "openCheckFaceFlag", "LiveDetectionStatus"),
        "签到码校验方法观察" to listOf("/widget/sign/pcStuSignController/checkSignCode"),
    )

    fun observe(bridge: DexKitBridge, loader: ClassLoader) {
        for ((feature, strings) in clues) {
            val found = linkedSetOf<String>()
            for (clue in strings) {
                val matches = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().usingStrings(clue)))
                for (match in matches) {
                    if (match.usingStrings.none { SignVerificationRules.matchesLiteral(it, clue) }) continue
                    if (match.className.startsWith("com.fredoseep.chaoxinghook.")) continue
                    if (match.methodName == "<clinit>") {
                        HookDiagnostics.record(feature, match.descriptor, "FOUND", "校验常量位于静态初始化；尚未确认实际校验方法")
                        found.add(match.descriptor)
                        val readers = match.usingFields.filter { it.usingType == FieldUsingType.Write }
                            .filter { it.field.className == match.className }
                            .flatMap { it.field.readers }.distinctBy { it.descriptor }
                        for (reader in readers) {
                            if (reader.methodName in setOf("<init>", "<clinit>")) continue
                            HookDiagnostics.record(feature, reader.descriptor, "FOUND",
                                "读取该初始化方法写入的字段；仅相关候选，未确认与校验常量的数据关系，未安装 Hook")
                        }
                        continue
                    }
                    if (match.methodName == "<init>" || Modifier.isAbstract(match.modifiers)) continue
                    found.add(match.descriptor)
                    val key = "$feature|${match.descriptor}"
                    if (key in installed) continue
                    try {
                        val method = match.getMethodInstance(loader)
                        val target = HookDiagnostics.signature(method)
                        HookDiagnostics.record(feature, target, "FOUND", "已精确匹配校验常量；需要进入对应页面确认调用")
                        HookRuntime.hookMethod(method, object : ModernHookCallback() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                HookDiagnostics.invoked(feature, target)
                            }
                        })
                        installed.add(key)
                        HookDiagnostics.record(feature, target, "INSTALLED", "只观察调用阶段；实际校验和签到结果由服务器确认")
                    } catch (error: Throwable) {
                        HookDiagnostics.record(feature, match.descriptor, "FAILED", error.javaClass.simpleName)
                    }
                }
            }
            if (found.isEmpty()) HookDiagnostics.record(feature, "DEX 常量查找", "UNSUPPORTED", "当前 DEX 未找到候选；可进入对应页面后重新查找")
        }
    }

    fun inspectNativeActivity(bridge: DexKitBridge, name: String): Boolean {
        if (name !in NATIVE_ACTIVITIES) return false
        val type = bridge.getClassData(name)
        if (type == null) {
            HookDiagnostics.record("签到原生页面代码结构", name, "UNSUPPORTED", "页面已经进入，但当前 DEX 无此类的代码数据；尚未定位校验实现")
            return false
        }
        for (data in type.methods) {
            if (data.methodName in setOf("<init>", "<clinit>")) continue
            val calls = data.invokes.filter { call ->
                call.className.startsWith("com.chaoxing.") ||
                    call.className == "android.app.Activity" && call.methodName in setOf("setResult", "finish", "startActivityForResult")
            }.map { "${it.className}#${it.methodName}" }.distinct()
            val fields = data.usingFields.map { "${it.field.className}#${it.field.fieldName}:${it.field.type.name}" }.distinct()
            if (calls.isEmpty() && fields.isEmpty()) continue
            HookDiagnostics.record("签到原生页面代码结构", data.descriptor, "FOUND",
                "调用：${calls.joinToString()}；字段类型：${fields.joinToString()}；仅静态名称，未读取值")
        }
        return true
    }

    val NATIVE_ACTIVITIES = setOf(
        "com.chaoxing.facedetection.compat.FaceDetectorCompatActivity",
        "com.chaoxing.android.scan.ScannerActivity",
    )
}
