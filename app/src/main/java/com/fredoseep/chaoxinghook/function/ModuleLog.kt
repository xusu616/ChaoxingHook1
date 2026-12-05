package com.fredoseep.chaoxinghook.function

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.fredoseep.chaoxinghook.BuildConfig
import java.io.PrintWriter
import java.io.StringWriter

enum class ModuleLogLevel(val priority: Int, val label: String) {
    Silent(Int.MAX_VALUE, "Silent"),
    Error(6, "Error"), Warn(5, "Warn"), Info(4, "Info"), Debug(3, "Debug"), Verbose(2, "Verbose");

    fun allows(priority: Int): Boolean = priority >= this.priority

    companion object {
        fun fromName(value: String): ModuleLogLevel = entries.firstOrNull { it.name == value } ?: Info
    }
}

/** 模块日志统一出口。Silent 关闭所有模块 Logcat 输出，状态报告仍独立更新。 */
object ModuleLog {
    // 读取用户等级前不输出，避免已选择 Silent 的用户在宿主启动时仍收到早期日志。
    @Volatile private var level = ModuleLogLevel.Silent
    @Volatile private var context: Context? = null
    @Volatile private var nextRefresh = 0L

    @JvmStatic
    fun initialize(value: Context) {
        context = value.applicationContext
        refresh()
    }

    @JvmStatic
    fun setLevel(value: ModuleLogLevel) { level = value }

    @JvmStatic
    fun currentLevel(): ModuleLogLevel = level

    fun refresh() {
        val ctx = context ?: return
        nextRefresh = SystemClock.elapsedRealtime() + 3000
        try {
            val name = if (ctx.packageName == BuildConfig.APPLICATION_ID) {
                HookReportProvider.readLevel(ctx).name
            } else ctx.contentResolver.call(HookReportProvider.URI, "settings", null, null)?.getString("level")
            if (name != null) level = ModuleLogLevel.fromName(name)
        } catch (_: Exception) {
            // 模块刚更新／Provider 暂时不可用时保留上次已知等级，不改变用户选择。
        }
    }

    private fun write(priority: Int, tag: String, message: String, error: Throwable?): Int {
        if (SystemClock.elapsedRealtime() >= nextRefresh) refresh()
        if (!level.allows(priority)) return 0
        val text = if (error == null) message else "$message\n${getStackTraceString(error)}"
        return Log.println(priority, tag, text)
    }

    @JvmStatic fun v(tag: String, message: String): Int = write(2, tag, message, null)
    @JvmStatic fun d(tag: String, message: String): Int = write(3, tag, message, null)
    @JvmStatic fun i(tag: String, message: String): Int = write(4, tag, message, null)
    @JvmStatic fun w(tag: String, message: String): Int = write(5, tag, message, null)
    @JvmStatic fun e(tag: String, message: String): Int = write(6, tag, message, null)
    @JvmStatic fun v(tag: String, message: String, error: Throwable): Int = write(2, tag, message, error)
    @JvmStatic fun d(tag: String, message: String, error: Throwable): Int = write(3, tag, message, error)
    @JvmStatic fun i(tag: String, message: String, error: Throwable): Int = write(4, tag, message, error)
    @JvmStatic fun w(tag: String, message: String, error: Throwable): Int = write(5, tag, message, error)
    @JvmStatic fun e(tag: String, message: String, error: Throwable): Int = write(6, tag, message, error)
    @JvmStatic fun getStackTraceString(error: Throwable): String {
        val output = StringWriter()
        error.printStackTrace(PrintWriter(output))
        return output.toString()
    }
}
