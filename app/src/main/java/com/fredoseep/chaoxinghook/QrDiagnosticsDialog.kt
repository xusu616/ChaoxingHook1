package com.fredoseep.chaoxinghook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nuke.ui.NukeButton
import dev.nuke.ui.NukeDialogSurface
import dev.nuke.ui.NukeText
import dev.nuke.ui.NukeTheme
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.window.WindowDialog

/** 正文统一放在 res/values/qr_diagnostics.xml，三种主题复用同一份研究记录。 */
@Composable
internal fun QrDiagnosticsDialog(style: UiStyle, onDismiss: () -> Unit) {
    val title = stringResource(R.string.qr_diagnostics_dialog_title)
    val message = stringResource(R.string.qr_diagnostics_dialog_content)
    val close = stringResource(R.string.qr_diagnostics_dialog_close)
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val maxContentHeight = with(LocalDensity.current) { windowHeight.toDp() * 0.5f }
    when (style) {
        UiStyle.Miuix -> WindowDialog(
            show = true,
            title = title,
            onDismissRequest = onDismiss,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                QrDiagnosticsDialogText(style, message, maxContentHeight)
                MiuixTextButton(text = close, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
        UiStyle.Nuke -> NukeDialogSurface(
            title = title,
            onDismiss = onDismiss,
            actions = { dismiss ->
                NukeButton(text = close, onClick = dismiss, modifier = Modifier.fillMaxWidth(), primary = false)
            },
        ) { _ ->
            QrDiagnosticsDialogText(style, message, maxContentHeight)
        }
        UiStyle.Material3 -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = { QrDiagnosticsDialogText(style, message, maxContentHeight) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(close) } },
        )
    }
}

@Composable
private fun QrDiagnosticsDialogText(style: UiStyle, message: String, maxHeight: Dp) {
    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
        SelectionContainer {
            when (style) {
                UiStyle.Miuix -> MiuixText(message, fontSize = 14.sp, lineHeight = 22.sp)
                UiStyle.Nuke -> NukeText(message, color = NukeTheme.colors.textPrimary, fontSize = 14, lineHeight = 22)
                UiStyle.Material3 -> Text(message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
