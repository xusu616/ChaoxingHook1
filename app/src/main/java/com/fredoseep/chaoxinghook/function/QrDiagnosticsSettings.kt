package com.fredoseep.chaoxinghook.function

import android.content.Context

/** 复用宿主的配置轮询，Silent 等级下也同步；每次切换使旧页面回调失效。 */
object QrDiagnosticsSettings {
    private data class State(val enabled: Boolean = false, val generation: Long = 0)
    @Volatile private var state = State()
    val enabled: Boolean get() = state.enabled
    val generation: Long get() = state.generation

    fun accepts(generation: Long): Boolean {
        val current = state
        return current.enabled && current.generation == generation
    }

    @Synchronized
    fun refresh(context: Context): Boolean {
        var source = "模块配置"
        val enabled = try {
            val values = requireNotNull(context.contentResolver.call(HookReportProvider.URI, "qrDiagnosticsSettings", null, null))
            // 兼容未提供新键的旧模块，维持默认关闭。
            if (values.containsKey("qrDiagnostics")) require(values.get("qrDiagnostics") is Boolean)
            values.getBoolean("qrDiagnostics", false)
        } catch (error: Exception) {
            // Provider 不可用或配置损坏时停止诊断，在报告中说明原因。
            source = "配置不可读 ${error.javaClass.simpleName}，已关闭诊断"
            false
        }
        val changed = state.enabled != enabled
        if (changed) {
            state = State(enabled, state.generation + 1)
            if (!enabled) {
                SignVerificationDiscovery.disableQrObservation()
                HookDiagnostics.clearQrDiagnostics()
            }
            TeacherQrDiagnostics.settingsChanged(state.generation)
        }
        HookDiagnostics.qrDiagnosticsSettings(enabled, source)
        return changed
    }
}
