package com.fredoseep.chaoxinghook

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.nuke.ui.NukePopupAnimationMode
import dev.nuke.ui.NukePopupMotionConfig
import dev.nuke.ui.NukeThemeConfig

/** 设置主页和导航目的地共用 Nuke 原生主题及弹层动效配置。 */
@Composable
internal fun rememberNukeSettingsTheme(style: UiStyle): NukeThemeConfig {
    val dark = isSystemInDarkTheme()
    return remember(style, dark) {
        NukeThemeConfig(
            darkTheme = dark,
            accent = style.accent,
            hapticsEnabled = true,
            immediatePressFeedback = true,
            popupMotion = NukePopupMotionConfig(
                animationMode = NukePopupAnimationMode.ExitAlignedToEnter,
                useDialogHost = true,
                predictiveExit = true,
            ),
        )
    }
}
