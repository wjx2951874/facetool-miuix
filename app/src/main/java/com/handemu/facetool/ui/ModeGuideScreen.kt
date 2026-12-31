package com.handemu.facetool.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.AppState
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.ShizukuShell
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 运行方式：一页搞定。照 Hyper录屏岛 的权限页做的——
 * TopAppBar + LazyColumn（12dp 间距）+ 一张 Card 排一串 CheckboxPreference，
 * 勾在右侧，勾上就是当前用的那个，点别的当场换掉并回到首页；不再有欢迎页，也没有第二步。
 */
@Composable
fun ModeGuideScreen(state: AppState, allowBack: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val color = MiuixTheme.colorScheme
    val scroll = MiuixScrollBehavior(rememberTopAppBarState())
    val shizukuInstalled = remember { ShizukuShell.installed(ctx) }

    // 进来就复核一遍：勾得起来的状态必须和真实情况一致
    LaunchedEffect(Unit) {
        state.refreshPermissions()
        state.detectRoot()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = color.surface,
        topBar = {
            TopAppBar(
                title = "运行方式",
                color = color.surface,
                titleColor = color.onSurface,
                scrollBehavior = scroll,
                navigationIcon = { if (allowBack) MiuixBackButton(onClick = onClose) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "modes") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    CheckboxPreference(
                        title = "Root",
                        summary = when {
                            state.rootChecking -> "正在检测…"
                            state.rootAvailable -> "已授权"
                            else -> "没检测到授权，需要 Magisk / KernelSU"
                        },
                        checked = state.mode == Mode.ROOT && state.rootAvailable,
                        checkboxLocation = CheckboxLocation.End,
                        onCheckedChange = { want ->
                            if (want) {
                                if (state.rootAvailable) {
                                    if (state.selectMode(Mode.ROOT)) state.finishGuide()
                                } else {
                                    state.detectRoot()
                                    state.toast("先检测 root，没检测到就不能选")
                                }
                            }
                        },
                    )
                    CheckboxPreference(
                        title = "Shizuku",
                        summary = when {
                            state.shizukuReady -> "已授权"
                            state.shizukuAlive -> "服务在跑，还没给授权"
                            shizukuInstalled -> "装了但服务没启动"
                            else -> "没装 Shizuku"
                        },
                        checked = state.mode == Mode.SHIZUKU && state.shizukuReady,
                        checkboxLocation = CheckboxLocation.End,
                        onCheckedChange = { want ->
                            if (want) {
                                when {
                                    !shizukuInstalled -> ShizukuShell.openInstallPage(ctx)
                                    !state.shizukuAlive -> ShizukuShell.openManager(ctx)
                                    !state.shizukuReady -> state.requestShizukuAuth()
                                    else -> if (state.selectMode(Mode.SHIZUKU)) state.finishGuide()
                                }
                            }
                        },
                    )
                    CheckboxPreference(
                        title = "普通模式",
                        summary = "什么权限都不要，只能手动导入文件",
                        checked = state.mode == Mode.NORMAL,
                        checkboxLocation = CheckboxLocation.End,
                        onCheckedChange = { want ->
                            if (want && state.selectMode(Mode.NORMAL)) state.finishGuide()
                        },
                    )
                }
            }

            // 缺什么就给一个能直接点的按钮，跟录屏岛那页一个思路
            val fixText: String? = when {
                state.mode == Mode.ROOT && !state.rootAvailable -> "重新检测 root"
                state.mode == Mode.SHIZUKU && !state.shizukuReady && state.shizukuAlive -> "去授权 Shizuku"
                state.mode == Mode.SHIZUKU && !state.shizukuReady && shizukuInstalled -> "打开 Shizuku"
                else -> null
            }
            if (fixText != null) {
                item(key = "fix") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(
                                text = "勾不起来的那项还没打通，点下面直接去处理",
                                fontSize = 13.sp,
                                color = color.onSurface.copy(alpha = 0.6f),
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    when (fixText) {
                                        "重新检测 root" -> state.detectRoot()
                                        "去授权 Shizuku" -> state.requestShizukuAuth()
                                        else -> ShizukuShell.openManager(ctx)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(fixText)
                            }
                        }
                    }
                }
            }
        }
    }
}
