package com.handemu.facetool.ui

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.AppState
import com.handemu.facetool.core.FaceFile
import com.handemu.facetool.core.FaceFormat
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.Prefs
import com.handemu.facetool.core.Storage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页：模式状态 → 一键提取 → 权限提示 → 已提取列表。除 Miuix 组件外不引入任何自绘控件。 */
@Composable
fun HomeScreen(
    state: AppState,
    onOpenSettings: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onImport: () -> Unit,
    onImportSystem: () -> Unit,
    onOpenDetail: (FaceFile) -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    val color = MiuixTheme.colorScheme

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = color.surface,
        topBar = {
            TopAppBar(
                title = "表盘工具",
                color = color.surface,
                titleColor = color.onSurface,
                scrollBehavior = scroll,
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(imageVector = rememberMiuixIcon(MiuixIcons.Symbol.Settings), contentDescription = "设置")
                    }
                },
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

            // ① 通道状态：照 Hyper录屏岛 首页那张卡，右上角压一个大对号 / 感叹号
            StatusCard(state = state, onClick = { state.openGuide() })

            Spacer(Modifier.height(12.dp))

            // 普通模式读不到别人家的 Android/data，导入才是主路径，所以排在最前
            val normal = state.mode == Mode.NORMAL
            if (normal) {
                ImportCard(state = state, onImport = onImport, onImportSystem = onImportSystem)
                Spacer(Modifier.height(12.dp))
            }

            // ② 一键提取
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "一键提取",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = color.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (normal) {
                            "自动扫缓存要 Shizuku / Root。普通模式读不到，用上面的导入"
                        } else {
                            "把小米运动健康缓存里的表盘取到 ${Storage.OUT_DIR_NAME}/${Storage.DIR_EXTRACT}/"
                        },
                        fontSize = 12.sp,
                        color = color.onSurface.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { state.scan() },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.busy) "提取中…" else "开始提取")
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.status,
                        fontSize = 12.sp,
                        color = color.onSurface.copy(alpha = 0.6f),
                    )
                }
            }

            // ③ 缺权限时的引导（只在真的缺时才出现）
            if (!state.hasAllFiles || (state.mode == Mode.SHIZUKU && !state.shizukuReady)) {
                Spacer(Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "还差一步授权",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = color.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (!state.hasAllFiles) {
                                "先给「所有文件访问权限」，才能读写表盘目录"
                            } else {
                                "Shizuku 已安装但还没给本应用授权"
                            },
                            fontSize = 12.sp,
                            color = color.onSurface.copy(alpha = 0.55f),
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                if (!state.hasAllFiles) onRequestAllFiles() else state.requestShizuku()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (!state.hasAllFiles) "去授权全盘访问" else "授权 Shizuku")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ④ 已提取列表：分「本轮 / 历史」两栏
            val shown = if (state.showRecent) state.recentFaces else state.historyFaces
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "表盘 ${state.faces.size} 个",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = color.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        ListTab("本轮 ${state.recentFaces.size}", state.showRecent) { state.showRecent = true }
                        Spacer(Modifier.width(6.dp))
                        ListTab("历史 ${state.historyFaces.size}", !state.showRecent) { state.showRecent = false }
                        Spacer(Modifier.width(4.dp))
                        TextButton(
                            text = "刷新",
                            onClick = { state.refreshFaces() },
                        )
                    }
                    Text(
                        text = if (state.showRecent) {
                            "这里只放最近一轮提取的结果。以前的都归到右侧「历史」，点表盘看详情与投递。"
                        } else {
                            "历史：更早提取过的表盘。内容重复的副本已自动隐藏。"
                        },
                        fontSize = 11.sp,
                        color = color.onSurface.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                    if (shown.isEmpty()) {
                        Text(
                            text = if (state.showRecent) {
                                "这一轮还没提取到表盘。先在小米运动健康里下载或打开一个表盘，再回来点提取。"
                            } else {
                                "还没有历史表盘。以前提取过的会出现在这里。"
                            },
                            fontSize = 12.sp,
                            color = color.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    } else {
                        shown.forEach { face ->
                            FaceRow(
                                face = face,
                                targets = state.installedTargets,
                                badge = state.badgeOf(face),
                                old = face.fileName !in state.recentNames,
                                onOpen = { onOpenDetail(face) },
                                onShareTo = { pkg -> state.share(face, pkg) },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ⑤ 手动兜底：有权限时放最后，当补充入口
            if (!normal) {
                ImportCard(state = state, onImport = onImport, onImportSystem = onImportSystem)
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 手动导入卡：内置浏览器是主入口，系统选择器留作兜底。 */
@Composable
private fun ImportCard(
    state: AppState,
    onImport: () -> Unit,
    onImportSystem: () -> Unit,
) {
    val color = MiuixTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
                Text(
                    text = "手动导入",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = color.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "在应用里翻手机目录挑 .bin，勾几个可以一起导入",
                    fontSize = 12.sp,
                    color = color.onSurface.copy(alpha = 0.55f),
                )
            }
            ArrowPreference(
                title = "浏览手机里的文件",
                summary = "从任意路径挑表盘，不用跳系统选择器",
                onClick = onImport,
            )
            ArrowPreference(
                title = "用系统选择器导入",
                summary = "部分机型看不到 Android/data 时再用",
                onClick = onImportSystem,
            )
        }
    }
}

/** 列表栏切换的小胶囊：选中用主题色实底，未选中只留文字。 */
@Composable
private fun ListTab(text: String, selected: Boolean, onClick: () -> Unit) {
    val color = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) color.primary else color.onSurface.copy(alpha = 0.55f),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) color.primary.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun FaceRow(
    face: FaceFile,
    targets: List<String>,
    badge: String?,
    old: Boolean = false,
    onOpen: () -> Unit,
    onShareTo: (String) -> Unit,
) {
    val color = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = rememberMiuixIcon(MiuixIcons.Symbol.File),
            contentDescription = null,
            tint = color.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = face.name,
                    fontSize = 14.sp,
                    color = color.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (face.cracked) {
                    Spacer(Modifier.width(6.dp))
                    Text(text = "已破解", fontSize = 10.sp, color = Color(0xFF34C759))
                }
                if (old) {
                    Spacer(Modifier.width(6.dp))
                    Text(text = "历史", fontSize = 10.sp, color = color.onSurface.copy(alpha = 0.45f))
                }
                if (badge != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        color = when (badge) {
                            "解析失败" -> Color(0xFFFF453A)
                            "重复" -> Color(0xFFFFB300)
                            else -> Color(0xFF34C759)
                        },
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(Storage.formatSize(face.size))
                    append(" · ")
                    append(Storage.formatTime(face.time))
                    append(" · ")
                    append(if (face.info.valid) FaceFormat.typeLabel(face.info.type) else "可能不是表盘")
                },
                fontSize = 11.sp,
                color = color.onSurface.copy(alpha = 0.5f),
            )
        }
        if (targets.isEmpty()) {
            // 两个工具都没装，只留一个系统分享，用户自己挑应用
            IconButton(onClick = { onShareTo(Prefs.TARGET_SYSTEM) }) {
                Icon(
                    imageVector = rememberMiuixIcon(MiuixIcons.Symbol.Share),
                    contentDescription = "发送到其他应用",
                    tint = color.onSurface.copy(alpha = 0.7f),
                )
            }
        } else {
            targets.forEach { pkg ->
                IconButton(onClick = { onShareTo(pkg) }) {
                    Icon(
                        imageVector = if (pkg == Prefs.TARGET_ASTROBOX) rememberMiuixIcon(MiuixIcons.Symbol.Send) else rememberMiuixIcon(MiuixIcons.Symbol.UploadCloud),
                        contentDescription = "发送到 ${Prefs.targetLabel(pkg)}",
                        tint = color.onSurface.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

private fun permissionSummary(state: AppState): String {
    val allFiles = if (state.hasAllFiles) "全盘权限已给" else "全盘权限未给"
    return when (state.mode) {
        Mode.SHIZUKU -> if (state.shizukuReady) "Shizuku 已授权 · $allFiles" else "Shizuku 未授权 · $allFiles"
        Mode.ROOT -> if (state.rootAvailable) "root 可用 · $allFiles" else "未检测到 root · $allFiles"
        else -> "只能手动导入 · $allFiles"
    }
}

/** 供设置页复用：把当前分享目标转成文案 */
fun targetSummary(pkg: String): String = Prefs.targetLabel(pkg)


/** 首页状态卡：就绪是绿卡 + 大对号，缺权限是红卡 + 感叹号，点它进运行方式。 */
@Composable
private fun StatusCard(state: AppState, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val color = MiuixTheme.colorScheme
    val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val ready = (state.mode == Mode.ROOT && state.rootAvailable) ||
        (state.mode == Mode.SHIZUKU && state.shizukuReady)
    val normal = state.mode == Mode.NORMAL
    val bg = when {
        ready -> if (dark) Color(0xFF1A3825) else Color(0xFFDFFAE4)
        normal -> if (dark) Color(0xFF3A2E12) else Color(0xFFFFF1CC)
        else -> if (dark) Color(0xFF3A1D1D) else Color(0xFFFDE3E3)
    }
    val tint = when {
        ready -> Color(0xFF34C759)
        normal -> Color(0xFFFFB300)
        else -> Color(0xFFFF453A)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        colors = CardDefaults.defaultColors(color = bg),
    ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp)) {
            StatusGlyph(
                glyph = if (ready) Glyph.Check else Glyph.Alert,
                tint = tint,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 27.dp, y = 31.dp)
                    .size(110.dp),
            )
            Column(modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 96.dp, bottom = 14.dp)) {
                Text(
                    text = when {
                        ready -> "通道就绪"
                        normal -> "现在是普通模式"
                        else -> "还差一步"
                    },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ready) color.onSurface else tint,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        ready -> "点我换运行方式，也可以直接开始提取"
                        normal -> "推荐用 Shizuku：装上点一下就授权，比 root 省事"
                        else -> "点我进运行方式，挑一条能用的通道"
                    },
                    fontSize = 15.sp,
                    color = color.onSurface.copy(alpha = 0.72f),
                )
            }
        }
    }
}

private enum class Glyph { Check, Alert }

/** 大对号 / 感叹号：圆环 + 两笔，跟录屏岛首页那个一模一样。 */
@Composable
private fun StatusGlyph(glyph: Glyph, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.085f
        drawCircle(
            color = tint.copy(alpha = 0.85f),
            radius = (w - strokeW) / 2f,
            style = Stroke(width = strokeW, cap = StrokeCap.Round),
        )
        when (glyph) {
            Glyph.Check -> {
                drawLine(tint, Offset(w * 0.29f, h * 0.52f), Offset(w * 0.44f, h * 0.67f), strokeW, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.44f, h * 0.67f), Offset(w * 0.72f, h * 0.34f), strokeW, StrokeCap.Round)
            }

            Glyph.Alert -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.28f), Offset(w * 0.5f, h * 0.58f), strokeW, StrokeCap.Round)
                drawCircle(tint, radius = strokeW * 0.9f, center = Offset(w * 0.5f, h * 0.72f))
            }
        }
    }
}
