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
import org.json.JSONObject
import java.io.File

/** 宿主只能发布代码诊断；读取仅允许模块本身，报告与用户配置分开存放。 */
class HookReportProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = requireNotNull(context)
        val caller = Binder.getCallingUid()
        if (method == "autoSignSettings" || method == "saveAutoSignSettings") {
            val packages = ctx.packageManager.getPackagesForUid(caller).orEmpty()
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
        if (method == "settings") {
            val packages = ctx.packageManager.getPackagesForUid(caller).orEmpty()
            require(caller == Process.myUid() || "com.chaoxing.mobile" in packages)
            return Bundle().apply { putString("level", readLevel(ctx).name) }
        }
        if (method == "rescan") {
            require(caller == Process.myUid())
            val prefs = ctx.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE)
            prefs.edit().putLong("scanRequest", prefs.getLong("scanRequest", 0) + 1).commit()
            return Bundle.EMPTY
        }
        if (method == "scanRequest") {
            require("com.chaoxing.mobile" in ctx.packageManager.getPackagesForUid(caller).orEmpty())
            return Bundle().apply { putLong("request", ctx.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE).getLong("scanRequest", 0)) }
        }
        if (method == "publish") {
            val packages = ctx.packageManager.getPackagesForUid(caller).orEmpty()
            require("com.chaoxing.mobile" in packages) { "只有学习通能发布诊断" }
            require(arg != null && arg.toByteArray(Charsets.UTF_8).size <= 1024 * 1024)
            val report = JSONObject(arg)
            require(report.has("entries") && report.has("sessionStarted"))
            val file = AtomicFile(reportFile(ctx))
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
        return Bundle().apply { putString("report", readReport(ctx)) }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    companion object {
        val URI: Uri = Uri.parse("content://com.fredoseep.chaoxinghook.diagnostics")
        fun readLevel(context: Context): ModuleLogLevel = ModuleLogLevel.fromName(
            context.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE).getString("level", "Info") ?: "Info")
        fun saveLevel(context: Context, level: ModuleLogLevel) {
            context.getSharedPreferences("hook_diagnostics", Context.MODE_PRIVATE).edit().putString("level", level.name).apply()
            ModuleLog.setLevel(level)
        }
        private fun reportFile(context: Context) = File(context.filesDir, "hook_diagnostics.json")
        fun readReport(context: Context): String? {
            val file = reportFile(context)
            if (!file.exists() && !File(file.path + ".bak").exists()) return null
            return AtomicFile(file).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
}
