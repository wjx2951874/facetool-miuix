package com.handemu.facetool.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.handemu.facetool.AppState
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.ShizukuShell
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Scan
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首屏引导，两步：
 * 0 欢迎 → 1 怎么拿表盘（Root / Shizuku / 普通 三选一）。
 *
 * 结构和 DemuConnect 的 OnboardingScreen 一致：StepPage 打底（64dp 图标 + title1 + body2），
 * 权限项一律 `Card { BasicComponent(...) }`，只有真没搞定才露出动作按钮，搞定就换成勾选框。
 * 选完不自动关页，底部主按钮才算数——否则点一下就跳回首页，会让人以为只是点了个提示。
 */
private const val STEP_WELCOME = 0
private const val STEP_MODE = 1

@Composable
fun ModeGuideScreen(state: AppState, allowBack: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val color = MiuixTheme.colorScheme
    val shizukuInstalled = remember { ShizukuShell.installed(ctx) }
    var step by remember { mutableIntStateOf(STEP_WELCOME) }

    // 进页面就真跑一次 su -c id 和权限复核：Root 卡能不能点只认这次结果，不认上次存的开关。
    LaunchedEffect(Unit) {
        state.refreshPermissions()
        state.detectRoot()
    }

    val canStart = state.mode == Mode.NORMAL ||
        (state.mode == Mode.SHIZUKU && state.shizukuReady) ||
        (state.mode == Mode.ROOT && state.rootAvailable)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(color.surface),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .statusBarsPadding()
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(if (allowBack) 44.dp else 60.dp))
                    when (step) {
                        STEP_MODE -> ModeStep(state = state, shizukuInstalled = shizukuInstalled)
                        else -> WelcomeStep()
                    }
                    Spacer(Modifier.height(24.dp))
                }

                // 从设置里重新进来时才给关闭；首次启动不给，免得绕过引导。
                if (allowBack) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = MiuixIcons.Close,
                                contentDescription = "关闭",
                                tint = color.onSurface,
                            )
                        }
                    }
                }
            }

            GuideControls(
                backText = when {
                    step > STEP_WELCOME -> "上一步"
                    allowBack -> "关闭"
                    else -> null
                },
                primaryText = if (step == STEP_WELCOME) "开始" else "开始使用",
                primaryEnabled = step == STEP_WELCOME || canStart,
                onBack = { if (step > STEP_WELCOME) step -= 1 else onClose() },
                onPrimary = {
                    if (step == STEP_WELCOME) step = STEP_MODE else state.finishGuide()
                },
            )
        }
    }
}

/** 欢迎页：讲清楚这工具干什么、为什么要权限。 */
@Composable
private fun WelcomeStep() {
    StepPage(
        icon = MiuixIcons.Scan,
        title = "Demu表盘Plus",
        subtitle = "把小米运动健康里已经下载好的表盘提取出来，整理、改名，再投给表盘工具安装。",
    ) {
        GuideCard {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("能做什么", style = MiuixTheme.textStyles.subtitle)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "一键把缓存里的表盘扒出来，存到「A 表盘破解」目录，列表里可以直接投给 AstroBox 或表盘自定义工具。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                Text("为什么要权限", style = MiuixTheme.textStyles.subtitle)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "表盘躺在别的应用的私有缓存里，系统不给普通应用读。下一步挑一种能拿到它的方式。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

/** 模式页：Root / Shizuku / 普通，三张同构卡，动作按钮只在需要时出现。 */
@Composable
private fun ModeStep(state: AppState, shizukuInstalled: Boolean) {
    val ctx = LocalContext.current
    StepPage(
        icon = MiuixIcons.Lock,
        title = "怎么拿到表盘文件",
        subtitle = "挑一种你机器上能用的方式，现在就验；验不过也能先用普通模式。",
    ) {
        // Root：进页面已经检测过，没检测到就不许选
        GuideCard {
            BasicComponent(
                title = "Root",
                summary = when {
                    state.rootChecking -> "正在检测…"
                    state.rootAvailable && state.mode == Mode.ROOT -> "已授权，正在使用"
                    state.rootAvailable -> "已授权"
                    else -> "没检测到授权（需要 Magisk / KernelSU）"
                },
                endActions = { if (state.rootAvailable && state.mode == Mode.ROOT) CheckMark() },
            )
            if (state.rootAvailable) {
                if (state.mode != Mode.ROOT) EndAction("用这个") { state.selectMode(Mode.ROOT) }
            } else {
                EndAction(
                    text = if (state.rootChecking) "检测中" else "重新检测",
                    enabled = !state.rootChecking,
                ) { state.detectRoot() }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Shizuku：点「授权」当场拉起系统授权框，回来再看状态
        GuideCard {
            BasicComponent(
                title = "Shizuku",
                summary = when {
                    state.shizukuReady && state.mode == Mode.SHIZUKU -> "已授权，正在使用"
                    state.shizukuReady -> "已授权"
                    state.shizukuAlive -> "服务在跑，还没给授权"
                    shizukuInstalled -> "装了，但服务没启动"
                    else -> "没装 Shizuku"
                },
                endActions = { if (state.shizukuReady && state.mode == Mode.SHIZUKU) CheckMark() },
            )
            when {
                state.shizukuReady && state.mode != Mode.SHIZUKU ->
                    EndAction("用这个") { state.selectMode(Mode.SHIZUKU) }

                state.shizukuAlive ->
                    EndAction("授权") { state.requestShizukuAuth() }

                shizukuInstalled ->
                    EndAction("打开 Shizuku") { ShizukuShell.openManager(ctx) }

                else ->
                    EndAction("去安装") { ShizukuShell.openInstallPage(ctx) }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 普通模式：永远可选，只是读不到缓存
        GuideCard {
            BasicComponent(
                title = "普通模式",
                summary = if (state.mode == Mode.NORMAL) "正在使用：只能手动导入文件" else "什么权限都不要，只能手动导入文件",
                endActions = { if (state.mode == Mode.NORMAL) CheckMark() },
            )
            if (state.mode != Mode.NORMAL) {
                EndAction("用这个") { state.selectMode(Mode.NORMAL) }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "选好点下面进来；想换随时从设置或首页回来重选。",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 统一页壳：图标 + 标题 + 副标题 + 内容，和 DemuConnect 引导页同一套间距。 */
@Composable
private fun StepPage(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MiuixTheme.textStyles.title1,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp),
        )
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** 卡片壳：统一走 Miuix Card。 */
@Composable
private fun GuideCard(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), content = content)
}

/** 卡片右下角的小动作，跟 BasicComponent 的标题区分开，一眼看出“还能再操作”。 */
@Composable
private fun EndAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        TextButton(text = text, onClick = onClick, enabled = enabled)
    }
}

/** 已选中的勾：Miuix 原生复选框固定 On 态，点击不改，纯状态标记。 */
@Composable
private fun CheckMark() {
    Checkbox(state = ToggleableState.On, onClick = {})
}

/** 底部控制条：左返回、右主键，主键是唯一出口。 */
@Composable
private fun GuideControls(
    backText: String?,
    primaryText: String,
    primaryEnabled: Boolean,
    onBack: () -> Unit,
    onPrimary: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(top = 12.dp, bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (backText != null) {
                Button(
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                    minHeight = 48.dp,
                ) {
                    Text(backText)
                }
            }
            Button(
                onClick = onPrimary,
                enabled = primaryEnabled,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.weight(1f),
                minHeight = 48.dp,
            ) {
                Text(primaryText)
            }
        }
    }
}
