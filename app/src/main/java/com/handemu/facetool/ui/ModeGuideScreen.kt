package com.handemu.facetool.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.AppState
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.ShizukuShell
import top.yukonga.miuix.kmp.basic.Button
import androidx.compose.foundation.layout.size
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Scan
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
    val shizukuInstalled = ShizukuShell.installed(ctx)
    var askInstall by remember { mutableStateOf(false) }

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
            // 首次启动：上面这段就是引导，讲清楚这工具干什么、为什么非要权限
            if (!allowBack) {
                item(key = "intro") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = rememberMiuixIcon(MiuixIcons.Symbol.Scan),
                            contentDescription = null,
                            tint = color.primary,
                            modifier = Modifier.size(64.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Demu表盘Plus",
                            style = MiuixTheme.textStyles.title1,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "把小米运动健康里已经下载好的表盘提取出来，整理好再投给表盘工具安装。",
                            fontSize = 14.sp,
                            color = color.onSurface.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
                item(key = "intro_card") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(
                                text = "为什么非要权限",
                                fontSize = 15.sp,
                                color = color.onSurface,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "表盘躺在别的应用的私有缓存里，系统不给普通应用读。下面挑一种能用得上的方式，选完就能开始提取。",
                                fontSize = 13.sp,
                                color = color.onSurface.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }

            if (!allowBack) {
                item(key = "modes_title") {
                    Text(
                        text = "选一种运行方式",
                        fontSize = 20.sp,
                        color = color.onSurface,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }
            }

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
                        title = "Shizuku（推荐）",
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
                                    // 顺序按「已经能用的先走」：已授权 -> 直接选中；
                                    // 在跑没授权 -> 当场要授权；装了没启动 -> 打开它；
                                    // 确实没装 -> 先弹窗确认，才跳下载页。
                                    state.shizukuReady -> if (state.selectMode(Mode.SHIZUKU)) state.finishGuide()
                                    state.shizukuAlive -> state.requestShizukuAuth()
                                    shizukuInstalled -> ShizukuShell.openManager(ctx)
                                    else -> askInstall = true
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

        // 没装 Shizuku 才问一句，别一言不合就跳网页
        if (askInstall) {
            OverlayDialog(
                show = true,
                title = "要装 Shizuku 吗？",
                summary = "它是免 root 的通道：装好用无线调试启动一次，回来点一下就能授权。确认后跳到官网下载页。",
                onDismissRequest = { askInstall = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = "先不用",
                        onClick = { askInstall = false },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            askInstall = false
                            ShizukuShell.openInstallPage(ctx)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("去下载")
                    }
                }
            }
        }
    }
}
