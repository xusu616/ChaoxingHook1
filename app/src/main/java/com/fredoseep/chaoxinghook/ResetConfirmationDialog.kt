package com.fredoseep.chaoxinghook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fredoseep.chaoxinghook.function.HookSettingRow
import dev.nuke.ui.NukeSimpleDialog
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.window.WindowDialog

/** 只在用户确认后执行重置，各主题使用自己的对话框与按钮。 */
@Composable
internal fun ResetConfirmationDialog(style: UiStyle, action: HookSettingRow.Action?, onDismiss: () -> Unit) {
    if (action == null) return
    val message = requireNotNull(action.confirm)
    when (style) {
        UiStyle.Miuix -> WindowDialog(
            show = true,
            title = action.title,
            summary = message,
            onDismissRequest = onDismiss,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiuixTextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                MiuixTextButton(text = "确认重置", onClick = {
                    onDismiss()
                    action.onClick()
                }, modifier = Modifier.weight(1f))
            }
        }
        UiStyle.Nuke -> NukeSimpleDialog(
            title = action.title,
            message = message,
            onDismiss = onDismiss,
            confirmText = "确认重置",
            dismissText = "取消",
            onConfirm = action.onClick,
        )
        UiStyle.Material3 -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(action.title) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    onDismiss()
                    action.onClick()
                }) { Text("确认重置") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        )
    }
}
