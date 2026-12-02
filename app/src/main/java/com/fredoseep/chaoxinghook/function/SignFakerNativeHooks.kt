package com.fredoseep.chaoxinghook.function

import android.content.Context
import com.fredoseep.chaoxinghook.xposed.HookRuntime
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback
import java.lang.reflect.Modifier

/** 修改版明确保留的接口；只启用取码，结果由宿主实际校验后报告。 */
object SignFakerNativeHooks {
    private const val OWNER = "org.aquamarine5.brainspark.chaoxingsignfaker.signer.ChaoxingSignCodeHookBridge"

    fun install(context: Context, loader: ClassLoader): Boolean {
        if (context.packageName != HookTarget.SignFakerFork.packageName) return false
        val type = HookRuntime.findClassIfExists(OWNER, loader) ?: return false
        val version = type.getDeclaredMethod("apiVersion")
        check(Modifier.isStatic(version.modifiers) && version.returnType == Int::class.javaPrimitiveType)
        if (version.invoke(null) != 1) {
            HookDiagnostics.record("随地大小签取码接口", OWNER, "UNSUPPORTED", "接口版本未适配，保留手动输入")
            return false
        }
        val enabled = type.getDeclaredMethod("isEnabled", String::class.java)
        val report = type.getDeclaredMethod("report", String::class.java, String::class.java)
        check(Modifier.isStatic(enabled.modifiers) && enabled.returnType == Boolean::class.javaPrimitiveType)
        check(Modifier.isStatic(report.modifiers) && report.returnType == Void.TYPE)
        HookRuntime.hookMethod(enabled, object : ModernHookCallback() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val kind = param.args[0] as String
                if (kind != "gesture" && kind != "code") return
                try {
                    val values = requireNotNull(context.contentResolver.call(HookReportProvider.URI, "signFakerSettings", null, null))
                    val key = if (kind == "gesture") "fetchGesture" else "fetchCode"
                    require(values.get(key) is Boolean)
                    param.setResult(values.getBoolean(key))
                } catch (error: Exception) {
                    HookDiagnostics.record("随地大小签取码接口", OWNER, "FAILED", "配置不可读：${error.javaClass.simpleName}；保留手动输入")
                }
            }
        })
        HookRuntime.hookMethod(report, object : ModernHookCallback() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val kind = param.args[0] as String
                val stage = param.args[1] as String
                if (kind !in setOf("gesture", "code") || stage !in setOf("FOUND", "VERIFIED", "FAILED", "CANCELLED", "UNSUPPORTED")) return
                val detail = when (stage) {
                    "VERIFIED" -> "原客户端真实校验通过，请点击签到；尚未提交账号"
                    "FOUND" -> "进入当前账号页面，正在读取并校验输入域"
                    "CANCELLED" -> "页面、配置或用户输入发生变化，未覆盖输入"
                    "UNSUPPORTED" -> "克隆会话未接入自动取码，保留原流程"
                    else -> "自动取码或校验失败，保留手动输入"
                }
                HookDiagnostics.record(if (kind == "gesture") "随地大小签手势取码" else "随地大小签签到码取码", OWNER, stage, detail)
            }
        })
        HookDiagnostics.record("随地大小签取码接口", OWNER, "INSTALLED", "接口 v1；无需混淆字段映射，手势和签到码独立开关")
        return true
    }
}
