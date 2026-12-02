package com.fredoseep.chaoxinghook

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

internal val LocalOpenDiagnostics = staticCompositionLocalOf<() -> Unit> {
    error("诊断导航未初始化")
}

/**
 * 设置页入口 —— 按当前 UI 风格分发到三套实现之一。
 *
 * | 风格 | 实现 | 组件库 |
 * |---|---|---|
 * | [UiStyle.Miuix] | [SettingsMiuixScreen] | MIUIX / HyperOS（`top.yukonga.miuix.kmp`） |
 * | [UiStyle.Nuke] | [SettingsNukeScreen] | Nuke（`dev.nuke.ui`，../nuke） |
 * | [UiStyle.Material3] | [SettingsMaterial3Screen] | Material 3（`androidx.compose.material3`） |
 *
 * 三者的业务逻辑完全共用（[HookSettingsState] + [com.fredoseep.chaoxinghook.function.buildHookSettingGroups] + [SettingsScaffold]），
 * 差别只在渲染层。风格存于 [SettingStore]，切换时由 [rememberUiStyleSwitcher] 重建 Activity。
 */
@Composable
fun SettingsRoot(startDiagnostics: Boolean = false) {
    val nav = rememberNavController()
    CompositionLocalProvider(LocalOpenDiagnostics provides { nav.navigate("diagnostics") { launchSingleTop = true } }) {
        NavHost(navController = nav, startDestination = if (startDiagnostics) "diagnostics" else "settings") {
            composable("settings") {
                when (rememberCurrentUiStyle()) {
                    UiStyle.Miuix -> SettingsMiuixScreen()
                    UiStyle.Nuke -> SettingsNukeScreen()
                    UiStyle.Material3 -> SettingsMaterial3Screen()
                }
            }
            composable("diagnostics") {
                HookDiagnosticsScreen(onBack = {
                    if (!nav.popBackStack()) nav.navigate("settings") { popUpTo("diagnostics") { inclusive = true } }
                })
            }
        }
    }
}
