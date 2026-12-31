package com.handemu.facetool.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.AppState
import com.handemu.facetool.core.BuildInfo
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.Prefs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val scroll = MiuixScrollBehavior()
    val color = MiuixTheme.colorScheme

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

            SectionTitle("运行模式")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    RadioButtonPreference(
                        title = "普通模式",
                        summary = "不用特权，只能把 .bin 手动导入进来",
                        selected = state.mode == Mode.NORMAL,
                        onClick = { state.applyMode(Mode.NORMAL) },
                    )
                    RadioButtonPreference(
                        title = "Shizuku 模式",
                        summary = "免 root，借 shell 身份读 Android/data 里的缓存",
                        selected = state.mode == Mode.SHIZUKU,
                        onClick = { state.applyMode(Mode.SHIZUKU) },
                    )
                    RadioButtonPreference(
                        title = "Root 模式",
                        summary = "需要 Magisk / KernelSU，比 Shizuku 稳",
                        selected = state.mode == Mode.ROOT,
                        onClick = { state.applyMode(Mode.ROOT) },
                    )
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
