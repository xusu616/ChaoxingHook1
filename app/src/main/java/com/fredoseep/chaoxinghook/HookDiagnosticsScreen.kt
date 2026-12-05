package com.fredoseep.chaoxinghook

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fredoseep.chaoxinghook.function.HookReportProvider
import com.fredoseep.chaoxinghook.function.HookTarget
import com.fredoseep.chaoxinghook.function.ModuleLogLevel
import dev.nuke.ui.NukeButton
import dev.nuke.ui.NukeSelectPreference
import dev.nuke.ui.NukeSettingGroup
import dev.nuke.ui.NukeTheme
import dev.nuke.ui.NukeTopAppBar
import dev.nuke.ui.nukeJellyClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.utils.MiuixIndication
import kotlin.math.roundToInt

private data class DiagnosticRow(val feature: String, val target: String, val stage: String, val detail: String, val method: Boolean)
private data class DiagnosticColors(val background: Color, val surface: Color, val text: Color, val secondary: Color, val accent: Color, val selected: Color, val error: Color)
private val LocalDiagnosticColors = staticCompositionLocalOf<DiagnosticColors> { error("诊断主题未初始化") }
private val diagnosticFilters = listOf("全部", "已挂钩", "未挂钩", "功能检查")

/** 三套原生主题共享报告状态，卡片、菜单和按压反馈按主题分别渲染。 */
@Composable
fun HookDiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val style = rememberCurrentUiStyle()
    var report by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var level by remember { mutableStateOf(HookReportProvider.readLevel(context)) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var requestMessage by remember { mutableStateOf<String?>(null) }
    var detailsExpanded by rememberSaveable { mutableStateOf(false) }
    var targetIndex by rememberSaveable { mutableIntStateOf(0) }
    val target = HookTarget.entries[targetIndex]

    LaunchedEffect(refresh, target) {
        report = null
        error = null
        requestMessage = null
        while (true) {
            val result = withContext(Dispatchers.IO) {
                runCatching { HookReportProvider.readReport(context, target)?.let(::JSONObject) }
            }
            report = result.getOrNull()
            error = result.exceptionOrNull()?.let { "报告读取失败：${it.javaClass.simpleName}" }
            delay(1500)
        }
    }
    val rows = remember(report) {
        val entries = report?.optJSONArray("entries")
        List(entries?.length() ?: 0) { index ->
            val row = entries!!.getJSONObject(index)
            DiagnosticRow(row.optString("feature"), row.optString("target"), row.optString("stage"), row.optString("detail"),
                row.optString("kind", if ('#' in row.optString("target")) "method" else "check") == "method")
        }
    }
    val filtered = rows.filter {
        when (filter) {
            1 -> it.method && it.stage in setOf("INSTALLED", "OBSERVED")
            2 -> it.method && it.stage in setOf("FOUND", "FAILED", "UNSUPPORTED")
            3 -> !it.method
            else -> true
        }
    }
    DiagnosticsTheme(style) {
        val colors = LocalDiagnosticColors.current
        val listContent: @Composable (PaddingValues) -> Unit = { padding ->
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "host") {
                    DiagnosticsCard(style) {
                        DiagnosticsSelectMenu(style, "选择应用", "各应用的报告独立保存", HookTarget.entries.map { it.label }, targetIndex) {
                            targetIndex = it
                            detailsExpanded = false
                        }
                        Row(
                            Modifier.fillMaxWidth().diagnosticClick(style, role = Role.Button) { detailsExpanded = !detailsExpanded }
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("目标应用", color = colors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(target.label, color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(if (detailsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = if (detailsExpanded) "收起应用详情" else "展开应用详情", tint = colors.secondary)
                        }
                        AnimatedVisibility(detailsExpanded) {
                            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(report?.let { "版本 ${it.optString("hostVersion")}  ·  PID ${it.optInt("pid")}" } ?: "尚未收到宿主诊断报告",
                                    color = colors.text, fontWeight = FontWeight.Medium)
                                Text(report?.optString("scanState") ?: "在 Xposed 勾选 ${target.label} 后重新打开该应用", color = colors.secondary, fontSize = 13.sp)
                                report?.optJSONObject("autoSignSettings")?.let {
                                    Text("实际生效  手势 ${if (it.optBoolean("gesture")) "开启" else "关闭"}  ·  签到码 ${if (it.optBoolean("code")) "开启" else "关闭"}",
                                        color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text("开关来源  ${it.optString("source")}", color = colors.secondary, fontSize = 12.sp)
                                }
                                report?.optJSONObject("signFakerSettings")?.let {
                                    Text("实际生效  忽略勾选 ${if (it.optBoolean("ignoreSelection")) "开启" else "关闭"}  ·  手势取码 ${if (it.optBoolean("fetchGesture")) "开启" else "关闭"}  ·  签到码取码 ${if (it.optBoolean("fetchCode")) "开启" else "关闭"}",
                                        color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                                report?.optJSONObject("qrDiagnosticsSettings")?.let {
                                    Text("二维码诊断  ${if (it.optBoolean("enabled")) "开启" else "关闭"}  ·  ${it.optString("source")}",
                                        color = colors.secondary, fontSize = 12.sp)
                                }
                                report?.let { Text("报告时间 ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.optLong("updatedAt")))}",
                                    color = colors.secondary, fontSize = 12.sp) }
                                Text("已挂钩表示安装成功；已触发表示观察到调用。签到结果以目标应用的逐账号结果为准。", color = colors.secondary, fontSize = 12.sp)
                            }
                        }
                        error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = colors.error, fontSize = 13.sp) }
                        requestMessage?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = colors.accent, fontSize = 13.sp) }
                        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DiagnosticsButton(style, "刷新报告", Modifier.weight(1f)) { refresh++ }
                            DiagnosticsButton(style, "重新查找 DEX", Modifier.weight(1f)) {
                                try {
                                    context.contentResolver.call(HookReportProvider.URI, "rescan", target.packageName, null)
                                    val launch = context.packageManager.getLaunchIntentForPackage(target.packageName)
                                    if (launch != null) {
                                        requestMessage = "已请求重扫，在 ${target.label} 前台执行"
                                        context.startActivity(launch)
                                    } else requestMessage = "未安装 ${target.label}"
                                } catch (failure: Exception) { requestMessage = "请求失败 ${failure.javaClass.simpleName}" }
                            }
                        }
                    }
                }
                item(key = "log-level") {
                    DiagnosticsCard(style) {
                        DiagnosticsLogMenu(style, level) {
                            HookReportProvider.saveLevel(context, it)
                            level = it
                        }
                    }
                }
                item(key = "filters") {
                    DiagnosticsFilters(style, filter, onSelect = { filter = it })
                    Text("${filtered.size} 个方法／检查项", Modifier.padding(start = 4.dp, top = 8.dp),
                        color = colors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                if (filtered.isEmpty()) item {
                    Text(if (report == null) "暂无报告，打开 ${target.label} 后自动更新" else "当前分类没有记录", color = colors.secondary)
                }
                items(filtered, key = { "${it.feature}|${it.target}" }) { row ->
                    DiagnosticsCard(style) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(row.feature, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(stageLabel(row), fontWeight = FontWeight.Medium, fontSize = 13.sp,
                                color = if (row.stage in setOf("FAILED", "UNSUPPORTED")) colors.error else colors.accent)
                            SelectionContainer { Text(row.target, color = colors.secondary, fontSize = 12.sp) }
                            if (row.detail.isNotEmpty()) Text(row.detail, color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }
        when (style) {
            UiStyle.Nuke -> Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
                NukeTopAppBar(title = "Hook 状态与日志", onBack = { onBack() })
                Box(Modifier.weight(1f)) { listContent(PaddingValues(0.dp)) }
            }
            UiStyle.Miuix -> MiuixScaffold(topBar = { MiuixDiagnosticsTopBar(onBack) }) { listContent(it) }
            UiStyle.Material3 -> MaterialDiagnosticsScaffold(onBack, listContent)
        }
    }
}

@Composable
private fun DiagnosticsTheme(style: UiStyle, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    when (style) {
        UiStyle.Miuix -> {
            val controller = remember { ThemeController(ColorSchemeMode.System) }
            MiuixTheme(controller = controller) {
                val scheme = MiuixTheme.colorScheme
                val colors = DiagnosticColors(scheme.background, scheme.surface, scheme.onSurface, scheme.onSurfaceSecondary,
                    scheme.primary, scheme.primaryContainer, scheme.error)
                CompositionLocalProvider(LocalDiagnosticColors provides colors, content = content)
            }
        }
        UiStyle.Nuke -> NukeTheme(config = rememberNukeSettingsTheme(style)) {
            val scheme = NukeTheme.colors
            val colors = DiagnosticColors(scheme.background, scheme.surface, scheme.textPrimary, scheme.textSecondary,
                scheme.accent, scheme.accent.copy(alpha = if (dark) 0.28f else 0.14f), Color(0xFFDB4561))
            CompositionLocalProvider(LocalDiagnosticColors provides colors, content = content)
        }
        UiStyle.Material3 -> MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = style.accent) else lightColorScheme(primary = style.accent)) {
            val scheme = MaterialTheme.colorScheme
            val colors = DiagnosticColors(scheme.background, scheme.surface, scheme.onSurface, scheme.onSurfaceVariant,
                scheme.primary, scheme.primaryContainer, scheme.error)
            CompositionLocalProvider(LocalDiagnosticColors provides colors, content = content)
        }
    }
}

@Composable
private fun DiagnosticsCard(style: UiStyle, content: @Composable ColumnScope.() -> Unit) {
    when (style) {
        UiStyle.Miuix -> MiuixCard(modifier = Modifier.fillMaxWidth(), content = content)
        UiStyle.Nuke -> NukeSettingGroup(title = null, modifier = Modifier.fillMaxWidth(), content = content)
        UiStyle.Material3 -> Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = LocalDiagnosticColors.current.surface), content = content)
    }
}

@Composable
private fun DiagnosticsButton(style: UiStyle, title: String, modifier: Modifier, onClick: () -> Unit) {
    when (style) {
        UiStyle.Miuix -> MiuixTextButton(text = title, onClick = onClick, modifier = modifier)
        UiStyle.Nuke -> NukeButton(text = title, onClick = onClick, modifier = modifier, primary = false)
        UiStyle.Material3 -> TextButton(onClick = onClick, modifier = modifier) { Text(title) }
    }
}

@Composable
private fun DiagnosticsLogMenu(style: UiStyle, level: ModuleLogLevel, onSelect: (ModuleLogLevel) -> Unit) {
    DiagnosticsSelectMenu(style, "日志等级", "Silent 关闭模块日志，Hook 状态继续更新",
        ModuleLogLevel.entries.map { it.label }, level.ordinal) { onSelect(ModuleLogLevel.entries[it]) }
}

@Composable
private fun DiagnosticsSelectMenu(style: UiStyle, title: String, description: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    when (style) {
        UiStyle.Miuix -> WindowDropdownPreference(items = options, selectedIndex = selectedIndex,
            title = title, summary = description, onSelectedIndexChange = onSelect)
        UiStyle.Nuke -> NukeSelectPreference(title = title, description = description, options = options.indices.toList(),
            selected = selectedIndex, optionLabel = { options[it] }, onSelected = onSelect, modifier = Modifier.fillMaxWidth())
        UiStyle.Material3 -> {
            var expanded by remember { mutableStateOf(false) }
            val colors = LocalDiagnosticColors.current
            Box {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, color = colors.text, fontWeight = FontWeight.SemiBold)
                        Text(description, color = colors.secondary, fontSize = 12.sp)
                    }
                    Text(options[selectedIndex], color = colors.accent, fontWeight = FontWeight.Medium)
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "选择$title", tint = colors.accent)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, shape = RoundedCornerShape(20.dp)) {
                    options.forEachIndexed { index, option ->
                        DropdownMenuItem(text = { Text(option, fontWeight = if (index == selectedIndex) FontWeight.SemiBold else FontWeight.Normal) },
                            trailingIcon = { if (index == selectedIndex) Icon(Icons.Filled.Check, contentDescription = "已选中") },
                            onClick = { expanded = false; onSelect(index) })
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsFilters(style: UiStyle, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val colors = LocalDiagnosticColors.current
    val motion: FiniteAnimationSpec<Float> = when (style) {
        UiStyle.Miuix -> tween(260, easing = FastOutSlowInEasing)
        UiStyle.Nuke -> spring(dampingRatio = 0.58f, stiffness = 380f)
        UiStyle.Material3 -> spring(dampingRatio = 0.92f, stiffness = 600f)
    }
    val position by animateFloatAsState(selectedIndex.toFloat(), animationSpec = motion, label = "诊断筛选位置")
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(18.dp)).padding(4.dp)) {
        val segmentWidth = maxWidth / diagnosticFilters.size
        Box(Modifier.offset { IntOffset((segmentWidth.toPx() * position).roundToInt(), 0) }
            .width(segmentWidth).height(44.dp).background(colors.selected, RoundedCornerShape(14.dp)))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            diagnosticFilters.forEachIndexed { index, title ->
                val selected = index == selectedIndex
                val color by animateColorAsState(if (selected) colors.accent else colors.secondary, tween(160), label = "筛选文字颜色")
                val click = if (style == UiStyle.Nuke) {
                    Modifier.nukeJellyClickable(role = Role.Tab) { onSelect(index) }.semantics { this.selected = selected }
                } else Modifier.selectable(selected = selected, role = Role.Tab,
                    interactionSource = null, indication = if (style == UiStyle.Miuix) MiuixIndication() else androidx.compose.material3.ripple(),
                    onClick = { onSelect(index) })
                Box(Modifier.weight(1f).height(44.dp).then(click), contentAlignment = Alignment.Center) {
                    Text(title, color = color, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Modifier.diagnosticClick(style: UiStyle, role: Role, onClick: () -> Unit): Modifier = when (style) {
    UiStyle.Nuke -> nukeJellyClickable(role = role) { onClick() }
    UiStyle.Miuix -> clickable(interactionSource = null, indication = MiuixIndication(), role = role, onClick = onClick)
    UiStyle.Material3 -> clickable(role = role, onClick = onClick)
}

@Composable
private fun MiuixDiagnosticsTopBar(onBack: () -> Unit) {
    val colors = LocalDiagnosticColors.current
    Box(Modifier.fillMaxWidth().background(colors.background).statusBarsPadding().height(64.dp), contentAlignment = Alignment.Center) {
        Text("Hook 状态与日志", color = colors.text, style = MiuixTheme.textStyles.title3)
        Box(Modifier.align(Alignment.CenterStart).padding(start = 8.dp).width(48.dp).height(48.dp)
            .diagnosticClick(UiStyle.Miuix, Role.Button, onBack), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = colors.text)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaterialDiagnosticsScaffold(onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(containerColor = LocalDiagnosticColors.current.background, topBar = {
        CenterAlignedTopAppBar(title = { Text("Hook 状态与日志", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } })
    }, content = content)
}

private fun stageLabel(row: DiagnosticRow): String = when (row.stage) {
    "FOUND" -> if (row.method) "已找到候选，尚未挂钩" else "已识别页面或功能特征"
    "INSTALLED" -> "已挂钩，等待触发"
    "OBSERVED" -> "已实际触发"
    "SUBMITTED" -> "已调用页面输入／提交，等待服务器结果"
    "DISABLED" -> "自动签到开关关闭"
    "VERIFIED" -> "客户端真实校验通过"
    "CANCELLED" -> "本次操作已取消，未提交"
    "NO_INPUT" -> "本页未检测到待签到输入"
    "UNSUPPORTED" -> if (row.feature == "签到页面识别" && row.detail.contains("输入元素")) "本页未检测到待签到输入" else "当前功能入口未适配"
    "FAILED" -> if (row.method) "挂钩失败" else "功能执行失败"
    else -> row.stage
}
