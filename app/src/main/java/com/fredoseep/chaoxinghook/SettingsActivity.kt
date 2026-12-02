package com.fredoseep.chaoxinghook

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.fredoseep.chaoxinghook.function.ConfigManager
import com.fredoseep.chaoxinghook.function.EmbeddedSettings

/**
 * 设置页入口：Compose UI，支持 MIUIX（HyperOS）/ Nuke / Material 3 三套风格。
 *
 * 具体渲染哪一套由 [SettingsRoot] 按 [SettingStore] 里的偏好分发；
 * 类名与 AndroidManifest 保持一致，原 XML 布局实现已由 Compose 重写。
 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ConfigManager.initialize(this)
        // Android 11+ 的包可见性：给宿主一个窄 URI 授权，使其能解析报告 Provider。
        for (target in com.fredoseep.chaoxinghook.function.HookTarget.entries) {
            try { packageManager.getApplicationInfo(target.packageName, 0) }
            catch (_: PackageManager.NameNotFoundException) { continue }
            grantUriPermission(target.packageName,
                com.fredoseep.chaoxinghook.function.HookReportProvider.URI.buildUpon().appendPath("host").build(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        com.fredoseep.chaoxinghook.function.ModuleLog.initialize(this)
        setContent {
            SettingsRoot(startDiagnostics = intent.getBooleanExtra("diagnostics", false))
        }
    }

    @Deprecated("Compatibility with native file tools")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!EmbeddedSettings.onActivityResult(this, requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }
}
