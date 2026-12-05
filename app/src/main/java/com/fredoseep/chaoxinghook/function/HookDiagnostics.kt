package com.fredoseep.chaoxinghook.function

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.fredoseep.chaoxinghook.function.ModuleLog as Log
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Executable
import java.util.concurrent.Executors

/** 只记录类、签名和执行阶段，不记录参数、账号、签到码或网页内容。 */
object HookDiagnostics {
    private val registry = HookStatusRegistry()
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    @Volatile private var context: Context? = null
    @Volatile private var scanState = "等待前台 ClassLoader"
    @Volatile private var scannedAt = 0L
    @Volatile private var effectiveAutoSign: JSONObject? = null
    @Volatile private var signFakerSettings: JSONObject? = null
    @Volatile private var qrDiagnosticsSettings: JSONObject? = null
    private val publish = Runnable { writer.execute { publishSnapshot() } }

    @JvmStatic
    fun initialize(value: Context) {
        context = value.applicationContext
        Log.initialize(value)
        QrDiagnosticsSettings.refresh(value)
        changed()
    }

    @JvmStatic
    fun feature(callback: Any): String {
        val owner = callback.javaClass.name.substringAfterLast('.').substringBefore('$')
        return when (owner) {
            "AdvertisementHook" -> "开屏／首页广告"
            "HomeFeedHook" -> "首页内容过滤"
            "ChatHook" -> "聊天过滤"
            "WebViewHooks" -> "网页入口"
            "SettingsEntryHook" -> "设置入口"
            "MainHook" -> "宿主初始化"
            "SignDexDiscovery" -> "签到 DEX 方法观察"
            "SignFakerHook" -> "实验性适配"
            "SignFakerCookieSession" -> "随地大小签网页会话"
            else -> owner
        }
    }

    @JvmStatic
    fun signature(method: Executable): String =
        "${method.declaringClass.name}#${method.name}(${method.parameterTypes.joinToString { it.name }})"

    @JvmStatic
    @Synchronized
    fun record(feature: String, target: String, stage: String, detail: String = "") {
        if (!QrDiagnosticsPolicy.allows(QrDiagnosticsSettings.enabled, feature, target)) return
        registry.update(feature, target, stage, detail)
        Log.i("CX.Diagnostics", "$feature $stage $target $detail")
        changed()
    }

    @JvmStatic
    @Synchronized
    fun invoked(feature: String, target: String) {
        if (!QrDiagnosticsPolicy.allows(QrDiagnosticsSettings.enabled, feature, target)) return
        if (registry.invoked(feature, target)) {
            Log.i("CX.Diagnostics", "$feature OBSERVED $target")
            changed()
        }
    }

    fun scanState(state: String, finished: Boolean = false) {
        scanState = state
        if (finished) scannedAt = System.currentTimeMillis()
        changed()
    }

    fun autoSignSettings(preferences: AutoSignPreferences, source: String) {
        val value = JSONObject().put("gesture", preferences.gesture).put("code", preferences.code).put("source", source)
        if (effectiveAutoSign?.toString() == value.toString()) return
        effectiveAutoSign = value
        changed()
    }

    fun signFakerSettings(preferences: SignFakerPreferences) {
        val value = JSONObject().put("ignoreSelection", preferences.ignoreSelection).put("fetchGesture", preferences.fetchGesture).put("fetchCode", preferences.fetchCode)
        if (signFakerSettings?.toString() == value.toString()) return
        signFakerSettings = value
        changed()
    }

    fun qrDiagnosticsSettings(enabled: Boolean, source: String) {
        val value = JSONObject().put("enabled", enabled).put("source", source)
        if (qrDiagnosticsSettings?.toString() == value.toString()) return
        qrDiagnosticsSettings = value
        changed()
    }

    @Synchronized
    fun clearQrDiagnostics() {
        registry.removeMatching { QrDiagnosticsPolicy.isQrEntry(it.feature, it.target) }
        changed()
    }

    private fun changed() {
        main.removeCallbacks(publish)
        main.postDelayed(publish, 350)
    }

    fun snapshot(): String {
        val host = context
        val version = host?.packageManager?.getPackageInfo(host.packageName, 0)?.versionName.orEmpty()
        val entries = JSONArray()
        registry.snapshot().forEach {
            entries.put(JSONObject().put("feature", it.feature).put("target", it.target)
                .put("stage", it.stage).put("detail", it.detail).put("calls", it.calls)
                .put("kind", if ('#' in it.target) "method" else "check"))
        }
        return JSONObject().put("hostPackage", host?.packageName).put("hostVersion", version).put("pid", Process.myPid())
            .put("sessionStarted", sessionStarted).put("updatedAt", System.currentTimeMillis())
            .put("scanState", scanState).put("scannedAt", scannedAt).put("autoSignSettings", effectiveAutoSign)
            .put("signFakerSettings", signFakerSettings).put("qrDiagnosticsSettings", qrDiagnosticsSettings)
            .put("entries", entries).toString()
    }

    private val sessionStarted = System.currentTimeMillis()

    private fun publishSnapshot() {
        val host = context ?: return
        if (HookTarget.fromPackage(host.packageName) == null || Application.getProcessName() != host.packageName) return
        try {
            host.contentResolver.call(HookReportProvider.URI, "publish", snapshot(), null)
        } catch (error: Exception) {
            Log.e("CX.Diagnostics", "无法向模块界面发布诊断，宿主内仍可查看", error)
        }
    }

    @JvmStatic
    fun show(value: Context) {
        val activity = value as? Activity ?: return
        val target = HookTarget.fromPackage(activity.packageName) ?: HookTarget.Chaoxing
        val host = HookTarget.fromPackage(activity.packageName) != null
        val text = TextView(activity).apply {
            setTextIsSelectable(true)
            setPadding(32, 24, 32, 24)
        }
        fun refresh() {
            text.text = try {
                val raw = if (host) snapshot() else HookReportProvider.readReport(activity)
                if (raw == null) "暂无目标应用报告。启用模块并重新打开目标应用后查看。"
                else describe(JSONObject(raw))
            } catch (error: Exception) {
                "无法读取诊断：${error.javaClass.simpleName}"
            }
        }
        refresh()
        val scroll = ScrollView(activity).apply { addView(text) }
        val dialog = AlertDialog.Builder(activity).setTitle("DEX 查找与 Hook 状态")
            .setView(scroll).setNegativeButton("关闭", null)
            .setNeutralButton("刷新", null).setPositiveButton(if (host) "重新查找 DEX" else "打开 ${target.label}", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { refresh() }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (host) {
                    if (target.isSignFaker) SignFakerHook.rescan() else SignDexDiscovery.rescan()
                    refresh()
                } else {
                    val intent = activity.packageManager.getLaunchIntentForPackage(target.packageName)
                    if (intent != null) activity.startActivity(intent)
                    else text.text = "未安装 ${target.label}"
                }
            }
        }
        dialog.show()
    }

    fun describe(report: JSONObject): String = buildString {
        val target = HookTarget.fromPackage(report.optString("hostPackage")) ?: HookTarget.Chaoxing
        append("${target.label} ${report.optString("hostVersion")} · 进程 ${report.optInt("pid")}\n")
        append("${report.optString("scanState")}\n")
        append("报告时间：${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(report.optLong("updatedAt")))}\n")
        append("独立模块显示最近一次运行报告；重启目标应用后生成新报告。\n")
        append("状态分别记录发现、安装和调用证据。签到结果以页面为准。\n\n")
        report.optJSONObject("autoSignSettings")?.let {
            append("实际生效：手势 ${if (it.optBoolean("gesture")) "开启" else "关闭"}，签到码 ${if (it.optBoolean("code")) "开启" else "关闭"}\n")
            append("来源：${it.optString("source")}\n\n")
        }
        report.optJSONObject("qrDiagnosticsSettings")?.let {
            append("二维码诊断：${if (it.optBoolean("enabled")) "开启" else "关闭"} · ${it.optString("source")}\n\n")
        }
        val entries = report.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until entries.length()) {
            val row = entries.getJSONObject(i)
            val label = when (row.optString("stage")) {
                "FOUND" -> "已找到候选"
                "INSTALLED" -> "已挂钩，待触发"
                "OBSERVED" -> "已实际触发"
                "SUBMITTED" -> "已调用页面提交，待确认结果"
                "VERIFIED" -> "客户端真实校验通过，待点击签到"
                "CANCELLED" -> "本次操作已取消，未提交"
                "DISABLED" -> "自动签到开关关闭"
                "NO_INPUT" -> "本页未检测到待签到输入"
                "UNSUPPORTED" -> "当前入口未适配"
                "FAILED" -> "失败"
                else -> row.optString("stage")
            }
            append("${row.optString("feature")}：$label\n${row.optString("target")}\n")
            if (row.optString("detail").isNotEmpty()) append("${row.optString("detail")}\n")
            append('\n')
        }
    }
}
