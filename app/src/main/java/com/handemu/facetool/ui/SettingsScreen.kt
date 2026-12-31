package com.handemu.facetool.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.AppState
import com.handemu.facetool.core.BuildInfo
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.Prefs
import com.handemu.facetool.core.Preset
import com.handemu.facetool.core.Storage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val scroll = MiuixScrollBehavior()
    val color = MiuixTheme.colorScheme
    var askCustomId by remember { mutableStateOf(false) }
    var draftId by remember { mutableStateOf(state.customId) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = color.surface,
        topBar = {
            TopAppBar(
                title = "设置",
                largeTitle = "设置",
                color = color.surface,
                titleColor = color.onSurface,
                largeTitleColor = color.onSurface,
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
            Spacer(Modifier.height(8.dp))

            SectionTitle("运行方式")
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "当前：${Mode.label(state.mode)}",
                    summary = "点进去重选，能不能用会先帮你检测",
                    onClick = { state.openGuide() },
                )
            }

            Spacer(Modifier.height(16.dp))

            SectionTitle("自检")
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "运行自检",
                    summary = "查通道身份、四个缓存目录、输出目录是否正常",
                    onClick = { state.diagnose() },
                )
                if (state.diag.isNotBlank()) {
                    Text(
                        text = state.diag,
                        style = MiuixTheme.textStyles.footnote1,
                        color = color.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            SectionTitle("破解规则")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    RadioButtonPreference(
                        title = "随机 ID",
                        summary = "30 + 10 位随机数字，跟原版一致",
                        selected = state.idRule == Preset.RANDOM,
                        onClick = { state.applyIdRule(Preset.RANDOM) },
                    )
                    RadioButtonPreference(
                        title = "顺序递增",
                        summary = "每破解一次 +1，编号连着好对",
                        selected = state.idRule == Preset.SEQ,
                        onClick = { state.applyIdRule(Preset.SEQ) },
                    )
                    RadioButtonPreference(
                        title = "自定义",
                        summary = "固定用 ${state.customId}，点这里改",
                        selected = state.idRule == Preset.CUSTOM,
                        onClick = {
                            state.applyIdRule(Preset.CUSTOM)
                            draftId = state.customId
                            askCustomId = true
                        },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            SectionTitle("记录")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = "已处理 ${state.processedSigs.size} 个",
                        summary = "破解/投递过的表盘会在这里打勾，点一下清空标记",
                        onClick = { state.resetProcessed() },
                    )
                    ArrowPreference(
                        title = "强制重拉",
                        summary = "清掉标记后重新扫一遍缓存，跟原版 forceRepull 一样",
                        onClick = { state.repull() },
                    )
                    if (state.report.dupes > 0) {
                        ArrowPreference(
                            title = "清理 ${state.report.dupes} 个重复副本",
                            summary = "内容完全相同的留一份，其余从输出目录删掉",
                            onClick = { state.cleanDuplicates() },
                        )
                    }
                    ArrowPreference(
                        title = "体检：${state.report.scanned} 个文件，${state.report.errors} 项错误 / ${state.report.warns} 项提醒 / ${state.report.dupes} 个重复",
                        summary = "关掉后随时可以在列表里看单个表盘的详情",
                        onClick = { state.refreshFaces() },
                    )
                }
            }

            if (state.history.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                text = "最近 ${state.history.size} 条",
                                fontSize = 14.sp,
                                color = color.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(text = "清空", onClick = { state.clearHistory() })
                        }
                        state.history.take(12).forEach { item ->
                            Text(
                                text = "${Storage.formatTime(item.time)}  ${item.title}  ${item.detail}",
                                fontSize = 11.sp,
                                color = color.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            SectionTitle("自动化")
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    checked = state.autoWatch,
                    onCheckedChange = { state.applyAutoWatch(it) },
                    title = "自动监听",
                    summary = "每 3 秒扫一次缓存目录，发现新表盘就自动提取",
                )
            }

            Spacer(Modifier.height(16.dp))

            SectionTitle("发送给谁")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    RadioButtonPreference(
                        title = "AstroBox",
                        summary = "moe.astralsight.astrobox",
                        selected = state.target == Prefs.TARGET_ASTROBOX,
                        onClick = { state.applyTarget(Prefs.TARGET_ASTROBOX) },
                    )
                    RadioButtonPreference(
                        title = "表盘自定义工具",
                        summary = "tech.pingx.watchface",
                        selected = state.target == Prefs.TARGET_WATCHFACE,
                        onClick = { state.applyTarget(Prefs.TARGET_WATCHFACE) },
                    )
                    RadioButtonPreference(
                        title = "系统分享面板",
                        summary = "自己挑应用发出去",
                        selected = state.target.isEmpty(),
                        onClick = { state.applyTarget(Prefs.TARGET_SYSTEM) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            SectionTitle("关于")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = "输出目录",
                        summary = state.outPath,
                        onClick = { state.toast(state.outPath) },
                    )
                    ArrowPreference(
                        title = "版本",
                        summary = "${BuildInfo.VERSION_NAME}（Miuix 版）",
                        onClick = {},
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        if (askCustomId) {
            OverlayDialog(
                show = true,
                title = "自定义表盘 ID",
                summary = "12 位，只留字母和数字，不够自动补 0。改完对之后所有破解生效。",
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

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
    )
}
