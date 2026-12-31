package com.handemu.facetool.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.handemu.facetool.core.FaceFile
import com.handemu.facetool.core.FaceFormat
import com.handemu.facetool.core.Prefs
import com.handemu.facetool.core.Preset
import com.handemu.facetool.core.Storage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 表盘详情：把头部字段摆出来 + 体检结果 + 三个动作（破解 / 投递 / 删除）。
 * 详情页只读 AppState，真正干活都调它的方法。
 */
@Composable
fun DetailScreen(state: AppState, face: FaceFile, onBack: () -> Unit) {
    val scroll = MiuixScrollBehavior()
    val color = MiuixTheme.colorScheme
    var askDelete by remember { mutableStateOf(false) }
    val dup = state.duplicateOf(face)
    val issues = state.issuesOf(face)

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = color.surface,
        topBar = {
            TopAppBar(
                title = "表盘详情",
                largeTitle = face.name,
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

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Field("名称", face.info.name ?: "（头部没写名字）")
                    Field("ID", face.info.id?.takeIf { it.isNotBlank() } ?: "（空）")
                    Field(
                        "类型",
                        if (face.info.valid) {
                            "${FaceFormat.typeLabel(face.info.type)}（0x${Integer.toHexString(face.info.type)}）"
                        } else {
                            "解析失败"
                        },
                    )
                    Field("大小", Storage.formatSize(face.size))
                    Field("修改时间", Storage.formatTime(face.time))
                    Field("文件", face.fileName)
                }
            }

            Spacer(Modifier.height(12.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "体检",
                        fontSize = 15.sp,
                        color = color.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (issues.isEmpty()) {
                        Text(
                            text = "头部字段都对，没发现问题。",
                            fontSize = 12.sp,
                            color = color.onSurface.copy(alpha = 0.55f),
                        )
                    } else {
                        issues.forEach { issue ->
                            Text(
                                text = when (issue.level) {
                                    2 -> "✕ ${issue.text}"
                                    1 -> "! ${issue.text}"
                                    else -> "· ${issue.text}"
                                },
                                fontSize = 12.sp,
                                color = when (issue.level) {
                                    2 -> Color(0xFFFF453A)
                                    1 -> Color(0xFFFFB300)
                                    else -> color.onSurface.copy(alpha = 0.55f)
                                },
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                    if (dup != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "和「${dup.name}」内容完全相同，删掉其中一个就行。",
                            fontSize = 12.sp,
                            color = Color(0xFFFFB300),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    ArrowPreference(
                        title = "破解并保存",
                        summary = "只改头部 ID 和名称，图片资源不动 · ID 规则：${Preset.label(state.idRule)}",
                        onClick = { state.crack(face) },
                    )
                    state.installedTargets.forEach { pkg ->
                        ArrowPreference(
                            title = "投递到 ${Prefs.targetLabel(pkg)}",
                            summary = "复制到 ${Storage.OUT_DIR_NAME}/ 再交给它安装",
                            onClick = { state.share(face, pkg) },
                        )
                    }
                    if (state.installedTargets.isEmpty()) {
                        ArrowPreference(
                            title = "用其他应用打开",
                            summary = "没装 AstroBox / 表盘自定义工具，先走系统分享",
                            onClick = { state.share(face, Prefs.TARGET_SYSTEM) },
                        )
                    }
                    ArrowPreference(
                        title = "删除这个表盘",
                        summary = "从输出目录里删掉，不影响手机里的缓存",
                        onClick = { askDelete = true },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        if (askDelete) {
            OverlayDialog(
                show = true,
                title = "删掉「${face.name}」？",
                summary = "只删 ${Storage.OUT_DIR_NAME}/ 里的这一份，手机缓存里的原表盘不动。",
                onDismissRequest = { askDelete = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = "算了",
                        onClick = { askDelete = false },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            askDelete = false
                            state.deleteFace(face)
                            onBack()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("删除")
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    val color = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = color.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = color.onSurface,
        )
    }
}
