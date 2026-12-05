package com.fredoseep.chaoxinghook.function

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.AtomicFile
import com.fredoseep.chaoxinghook.BuildConfig
import org.json.JSONObject
import java.io.File

/** 宿主只能发布代码诊断；读取仅允许模块本身，报告与用户配置分开存放。 */
class HookReportProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = requireNotNull(context)
        val caller = Binder.getCallingUid()
        val packages = ctx.packageManager.getPackagesForUid(caller).orEmpty()
        if (method == "signFakerSettings") {
            require(packages.any { HookTarget.fromPackage(it)?.isSignFaker == true })
            val preferences = readSignFakerPreferences(ctx)
            return Bundle().apply {
                putBoolean("ignoreSelection", preferences.ignoreSelection)
                putBoolean("fetchGesture", preferences.fetchGesture)
                putBoolean("fetchCode", preferences.fetchCode)
                putBoolean("qrDiagnostics", preferences.qrDiagnostics)
            }
        }
        if (method == "autoSignSettings" || method == "saveAutoSignSettings") {
            require(caller == Process.myUid() || "com.chaoxing.mobile" in packages)
            if (method == "saveAutoSignSettings") {
                val values = requireNotNull(extras)
                require(values.get("gesture") is Boolean && values.get("code") is Boolean)
                AutoSignSettingsAccess.saveLocal(ctx, AutoSignPreferences(values.getBoolean("gesture"), values.getBoolean("code")))
            }
            return Bundle().apply {
                AutoSignSettingsAccess.readLocal(ctx)?.let { putBoolean("gesture", it.gesture); putBoolean("code", it.code) }
            }
        }
        if (method == "settings" || method == "qrDiagnosticsSettings") {
            require(caller == Process.myUid() || packages.any { HookTarget.fromPackage(it) != null })
            return Bundle().apply {
                if (method == "settings") putString("level", readLevel(ctx).name)
                else putBoolean("qrDiagnostics", readSignFakerPreferences(ctx).qrDiagnostics)
            }
        }
        if (method == "rescan") {
            require(caller == Process.myUid())
            val target = requireNotNull(HookTarget.fromPackage(arg ?: HookTarget.Chaoxing.packageName))
            val prefs = ctx.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE)
            val key = scanKey(target)
            prefs.edit().putLong(key, prefs.getLong(key, 0) + 1).commit()
            return Bundle.EMPTY
        }
        if (method == "scanRequest") {
            val target = requireNotNull(HookTarget.fromPackage(arg ?: HookTarget.Chaoxing.packageName))
            require(target.packageName in packages)
            return Bundle().apply { putLong("request", ctx.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE).getLong(scanKey(target), 0)) }
        }
        if (method == "publish") {
            require(arg != null && arg.toByteArray(Charsets.UTF_8).size <= 1024 * 1024)
            val report = JSONObject(arg)
            val target = requireNotNull(HookTarget.fromPackage(report.optString("hostPackage", HookTarget.Chaoxing.packageName)))
            require(target.packageName in packages) { "只能发布当前目标应用的诊断" }
            require(report.has("entries") && report.has("sessionStarted"))
            val file = AtomicFile(reportFile(ctx, target))
            val stream = file.startWrite()
            try {
                stream.write(arg.toByteArray(Charsets.UTF_8))
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
            return Bundle.EMPTY
        }
        require(caller == Process.myUid()) { "诊断报告只允许模块读取" }
        require(method == "read")
        val target = requireNotNull(HookTarget.fromPackage(arg ?: HookTarget.Chaoxing.packageName))
        return Bundle().apply { putString("report", readReport(ctx, target)) }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    companion object {
        val URI: Uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.diagnostics")
        private fun readSignFakerPreferences(context: Context): SignFakerPreferences {
            val file = ConfigStorage.file(context)
            return if (file.exists() || File(file.path + ".bak").exists()) {
                AtomicFile(file).openRead().use { SignFakerPreferencesCodec.read(ConfigStorage.readText(it)) }
            } else SignFakerPreferences()
        }
        fun readLevel(context: Context): ModuleLogLevel = ModuleLogLevel.fromName(
            context.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE).getString("level", "Info") ?: "Info")
        fun saveLevel(context: Context, level: ModuleLogLevel) {
            context.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE).edit().putString("level", level.name).apply()
            ModuleLog.setLevel(level)
        }
        private fun scanKey(target: HookTarget) = if (target == HookTarget.Chaoxing) "scanRequest" else "scanRequest.${target.packageName}"
        private fun reportFile(context: Context, target: HookTarget) = File(context.filesDir,
            if (target == HookTarget.Chaoxing) "hook_diagnostics.json" else "hook_diagnostics.${target.packageName}.json")
        fun readReport(context: Context, target: HookTarget = HookTarget.Chaoxing): String? {
            val file = reportFile(context, target)
            if (!file.exists() && !File(file.path + ".bak").exists()) return null
            return AtomicFile(file).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
}
