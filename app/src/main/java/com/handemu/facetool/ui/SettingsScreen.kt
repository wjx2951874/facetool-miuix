package com.handemu.facetool.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.AppState
import com.handemu.facetool.BuildConfig
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.Prefs
import com.handemu.facetool.core.Preset
import com.handemu.facetool.core.Sharing
import com.handemu.facetool.core.Storage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlaySpinnerPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置页：按「能不能跑 → 破解成什么样 → 发给谁 → 存在哪 → 干过什么」排，
 * 每段一张卡，段标题 13sp 灰字，卡内一律 16dp 边距、行高靠 preference 自己撑。
 */
@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val scroll = MiuixScrollBehavior()
    val color = MiuixTheme.colorScheme
    val ctx = LocalContext.current
    var askCustomId by remember { mutableStateOf(false) }
    var askClear by remember { mutableStateOf(false) }
    var draftId by remember { mutableStateOf(state.customId) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = color.surface,
        topBar = {
            TopAppBar(
                title = "设置",
                color = color.surface,
                titleColor = color.onSurface,
                scrollBehavior = scroll,
                navigationIcon = { MiuixBackButton(onClick = onBack) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))

            // ⓪ 外观：跟 HyperFlow 设置里那个深色模式一样，下拉气泡多选一，不用单选圆圈
            SectionTitle("外观")
            Card(modifier = Modifier.fillMaxWidth()) {
                val themeValues = listOf("system", "light", "dark")
                val themeLabels = listOf("跟随系统", "浅色", "深色")
                val themeIndex = themeValues.indexOf(state.themeMode).coerceAtLeast(0)
                OverlaySpinnerPreference(
                    title = "界面外观",
                    summary = "可以只改这个 App 的外观，不改系统",
                    items = themeLabels.mapIndexed { i, label ->
                        DropdownItem(
                            text = label,
                            selected = i == themeIndex,
                            onClick = { state.applyTheme(themeValues[i]) },
                        )
                    },
                    selectedIndex = themeIndex,
                    renderInRootScaffold = true,
                    collapseOnSelection = true,
                    onSelectedIndexChange = { i -> state.applyTheme(themeValues[i]) },
                )
            }

            Spacer(Modifier.height(14.dp))

            // ① 运行方式：模式、监听、自检
            SectionTitle("运行方式")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = Mode.label(state.mode),
                        summary = modeSummary(state),
                        onClick = { state.openGuide() },
                    )
                    SwitchPreference(
                        checked = state.autoWatch,
                        onCheckedChange = { state.applyAutoWatch(it) },
                        title = "自动监听",
                        summary = if (Mode.canAutoScan(state.mode)) {
                            "每 3 秒扫一次缓存，发现新表盘就自动提取"
                        } else {
                            "普通模式读不到缓存，先换成 Shizuku 或 Root"
                        },
                    )
                    ArrowPreference(
                        title = "运行自检",
                        summary = "查通道身份、缓存目录和输出目录能不能读",
                        onClick = { state.diagnose() },
                    )
                }
            }
            if (state.diag.isNotBlank()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = state.diag,
                        fontSize = 11.sp,
                        color = color.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ② 破解规则
            SectionTitle("破解规则")
            Card(modifier = Modifier.fillMaxWidth()) {
                val rules = listOf(Preset.RANDOM, Preset.SEQ, Preset.CUSTOM)
                val ruleIndex = rules.indexOf(state.idRule).coerceAtLeast(0)
                val customSummary = "一直用 ${state.customId.takeIf { it.isNotBlank() } ?: "（还没填）"}"
                OverlaySpinnerPreference(
                    title = "ID 规则",
                    summary = when (state.idRule) {
                        Preset.SEQ -> "每破解一次 +1"
                        Preset.CUSTOM -> customSummary
                        else -> "30 打头 + 10 位随机数字"
                    },
                    items = listOf(
                        DropdownItem(
                            text = "随机 ID",
                            summary = "30 打头 + 10 位随机数字，和原版一致",
                            selected = ruleIndex == 0,
                            onClick = { state.applyIdRule(Preset.RANDOM) },
                        ),
                        DropdownItem(
                            text = "顺序递增",
                            summary = "每破解一次 +1",
                            selected = ruleIndex == 1,
                            onClick = { state.applyIdRule(Preset.SEQ) },
                        ),
                        DropdownItem(
                            text = "固定 ID",
                            summary = customSummary,
                            selected = ruleIndex == 2,
                            onClick = { state.applyIdRule(Preset.CUSTOM) },
                        ),
                    ),
                    selectedIndex = ruleIndex,
                    renderInRootScaffold = true,
                    collapseOnSelection = true,
                    onSelectedIndexChange = { i -> state.applyIdRule(rules[i]) },
                )
                // 改 ID 值单独一行：下拉收起后再弹窗，不会和气泡抢层级
                if (state.idRule == Preset.CUSTOM) {
                    ArrowPreference(
                        title = "固定 ID 值",
                        summary = state.customId.takeIf { it.isNotBlank() } ?: "还没填，点这里填 12 位",
                        onClick = {
                            draftId = state.customId
                            askCustomId = true
                        },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ③ 投递目标
            SectionTitle("发给谁")
            Card(modifier = Modifier.fillMaxWidth()) {
                val targets = listOf(Prefs.TARGET_ASTROBOX, Prefs.TARGET_WATCHFACE, Prefs.TARGET_SYSTEM)
                val targetIndex = targets.indexOf(state.target).coerceAtLeast(0)
                fun targetHint(pkg: String): String = when {
                    pkg.isEmpty() -> "每次自己挑应用"
                    Sharing.canReceive(ctx, pkg) -> "已安装"
                    else -> "没装，选了会先弹安装入口"
                }
                OverlaySpinnerPreference(
                    title = "投递目标",
                    summary = Prefs.targetLabel(state.target),
                    items = listOf(
                        DropdownItem(
                            text = "AstroBox",
                            summary = targetHint(Prefs.TARGET_ASTROBOX),
                            selected = targetIndex == 0,
                            onClick = { state.applyTarget(Prefs.TARGET_ASTROBOX) },
                        ),
                        DropdownItem(
                            text = "表盘自定义工具",
                            summary = targetHint(Prefs.TARGET_WATCHFACE),
                            selected = targetIndex == 1,
                            onClick = { state.applyTarget(Prefs.TARGET_WATCHFACE) },
                        ),
                        DropdownItem(
                            text = "系统分享面板",
                            summary = targetHint(Prefs.TARGET_SYSTEM),
                            selected = targetIndex == 2,
                            onClick = { state.applyTarget(Prefs.TARGET_SYSTEM) },
                        ),
                    ),
                    selectedIndex = targetIndex,
                    renderInRootScaffold = true,
                    collapseOnSelection = true,
                    onSelectedIndexChange = { i -> state.applyTarget(targets[i]) },
                )
            }

            Spacer(Modifier.height(14.dp))

            // ④ 输出与清理
            SectionTitle("输出与清理")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = "输出目录",
                        summary = "${state.outPath} · 点一下复制路径",
                        onClick = {
                            copyPath(ctx, state.outPath)
                            state.toast("路径已复制")
                        },
                    )
                    if (state.report.dupes > 0) {
                        ArrowPreference(
                            title = "清理 ${state.report.dupes} 个重复副本",
                            summary = "内容完全相同的只留一份",
                            onClick = { state.cleanDuplicates() },
                        )
                    }
                    ArrowPreference(
                        title = "强制重拉",
                        summary = "清掉已提取标记，把缓存重新扫一遍",
                        onClick = { state.repull() },
                    )
                    ArrowPreference(
                        title = "清空输出目录",
                        summary = "删掉 ${Storage.OUT_DIR_NAME}/ 里的所有文件，删了找不回",
                        onClick = { askClear = true },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ⑤ 记录
            SectionTitle("记录")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = "已处理 ${state.processedSigs.size} 个表盘",
                        summary = "破解、投递过的会打勾；点一下清空这些标记",
                        onClick = { state.resetProcessed() },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (state.history.isEmpty()) "还没有操作记录" else "最近 ${state.history.size} 条",
                            fontSize = 14.sp,
                            color = color.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.history.isNotEmpty()) {
                            TextButton(text = "清空", onClick = { state.clearHistory() })
                        }
                    }
                    state.history.take(10).forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = Storage.formatTime(item.time),
                                fontSize = 11.sp,
                                color = color.onSurface.copy(alpha = 0.4f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${item.title} ${item.detail}",
                                fontSize = 12.sp,
                                color = color.onSurface.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            Spacer(Modifier.height(14.dp))

            // ⑥ 关于
            SectionTitle("关于")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = "版本",
                        summary = "${BuildConfig.VERSION_NAME}（Miuix 版 · versionCode ${BuildConfig.VERSION_CODE}）",
                        onClick = {},
                    )
                    ArrowPreference(
                        title = "Demu 表盘工具",
                        summary = "handemu.com · com.handemu.facetool",
                        onClick = {},
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        if (askClear) {
            OverlayDialog(
                show = true,
                title = "清空输出目录",
                summary = "会删掉 ${Storage.OUT_DIR_NAME}/ 里的 ${state.faces.size} 个文件，删了找不回来。",
                onDismissRequest = { askClear = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = "算了",
                        onClick = { askClear = false },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            askClear = false
                            state.clearAll()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("清空")
                    }
                }
            }
        }

        if (askCustomId) {
            OverlayDialog(
                show = true,
                title = "固定表盘 ID",
                summary = "12 位字母数字，短了自动补 0。存下来之后每次破解都用它。",
                onDismissRequest = { askCustomId = false },
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    TextField(
                        value = draftId,
                        onValueChange = { draftId = it.take(12) },
                        label = "ID",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { askCustomId = false },
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                state.applyCustomId(draftId)
                                askCustomId = false
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("保存")
                        }
                    }
                }
            }
        }
    }
}

/** 一行说清「现在到底能不能跑」，省得用户去猜状态卡。 */
private fun modeSummary(state: AppState): String = when (state.mode) {
    Mode.SHIZUKU -> if (state.shizukuReady) {
        "已授权 · 点这里换运行方式"
    } else {
        "Shizuku 没给授权 · 点这里处理"
    }

    Mode.ROOT -> if (state.hasAllFiles) "root 通道 · 全盘已授权" else "root 通道 · 全盘未授权"
    else -> if (state.hasAllFiles) "手动导入模式 · 全盘已授权" else "手动导入模式 · 全盘未授权"
}

private fun copyPath(ctx: Context, path: String) {
    runCatching {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("path", path))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
    )
}
