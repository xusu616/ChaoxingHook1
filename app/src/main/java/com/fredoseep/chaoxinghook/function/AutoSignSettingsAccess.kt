package com.fredoseep.chaoxinghook.function

import android.content.Context
import android.os.Bundle
import android.util.AtomicFile
import java.io.File

/** 独立模块持有自动签到开关；Provider 不可用时明确使用原有宿主配置。 */
object AutoSignSettingsAccess {
    fun readLocal(context: Context): AutoSignPreferences? = synchronized(ConfigStorage::class.java) {
        val file = ConfigStorage.file(context)
        if (!file.exists() && !File(file.path + ".bak").exists()) return@synchronized null
        AtomicFile(file).openRead().use { AutoSignPreferencesCodec.read(ConfigStorage.readText(it)) }
    }

    fun saveLocal(context: Context, preferences: AutoSignPreferences) = synchronized(ConfigStorage::class.java) {
        val file = ConfigStorage.file(context)
        val text = if (file.exists() || File(file.path + ".bak").exists()) {
            AtomicFile(file).openRead().use(ConfigStorage::readText)
        } else ""
        ConfigStorage.write(context, AutoSignPreferencesCodec.replace(text, preferences))
    }

    @JvmStatic
    fun resolve(context: Context, localGesture: Boolean, localCode: Boolean): AutoSignPreferences {
        val local = AutoSignPreferences(localGesture, localCode)
        try {
            val settings = context.contentResolver.call(HookReportProvider.URI, "autoSignSettings", null, null)
                ?: throw IllegalStateException("模块未返回开关")
            if (!settings.containsKey("gesture") || !settings.containsKey("code")) {
                HookDiagnostics.autoSignSettings(local, "学习通本地配置（模块尚未保存签到开关）")
                return local
            }
            val effective = AutoSignPreferences(settings.getBoolean("gesture"), settings.getBoolean("code"))
            HookDiagnostics.autoSignSettings(effective, "独立模块设置（已同步）")
            return effective
        } catch (error: Exception) {
            HookDiagnostics.autoSignSettings(local, "学习通本地配置（模块读取失败：${error.javaClass.simpleName}）")
            ModuleLog.w("CX.AutoSign", "自动签到开关无法同步，使用宿主已保存配置", error)
            return local
        }
    }

    @JvmStatic
    fun saveFromHost(context: Context, gesture: Boolean, code: Boolean) {
        val extras = Bundle().apply { putBoolean("gesture", gesture); putBoolean("code", code) }
        checkNotNull(context.contentResolver.call(HookReportProvider.URI, "saveAutoSignSettings", null, extras))
    }
}
