package com.handemu.facetool.ui

import android.os.Environment
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handemu.facetool.core.FaceFormat
import com.handemu.facetool.core.Storage
import java.io.File
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior

/**
 * 应用内文件选择：原版用 FilePicker 这个独立 Activity 实现，这里用 Miuix 重画成一页。
 * 只管「浏览安卓路径 → 勾表盘文件 → 交回首页导入」，不碰系统文件选择器（那套在很多机型上
 * 根本进不到 Android/data，普通用户拿不到表盘）。
 */
@Composable
fun PickerScreen(
    startPath: String? = null,
    onPick: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val color = MiuixTheme.colorScheme
    val scroll = MiuixScrollBehavior()
    val root = Environment.getExternalStorageDirectory() ?: File("/sdcard")

    var cur by remember {
        mutableStateOf(
            startPath?.let { File(it) }?.takeIf { it.isDirectory } ?: root
        )
    }
    // 勾选的文件路径，跨目录保留，勾完可以继续翻别的目录
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }

    val entries = remember(cur.path) {
        val list = runCatching { cur.listFiles()?.toList() ?: emptyList() }.getOrDefault(emptyList())
        val dirs = list.filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name.lowercase() }
        val files = list.filter { it.isFile && looksLikeFace(it) }
            .sortedBy { it.name.lowercase() }
        dirs to files
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = color.surface,
        topBar = {
            TopAppBar(
                title = "选择表盘文件",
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
            Spacer(Modifier.height(4.dp))

            // 当前路径 + 上一级 / 根目录
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = cur.absolutePath,
                        fontSize = 12.sp,
                        color = color.onSurface.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            text = "上一级",
                            onClick = { cur.parentFile?.let { cur = it } },
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(text = "根目录", onClick = { cur = root })
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (picked.isEmpty()) "未选" else "已选 ${picked.size} 个",
                            fontSize = 12.sp,
                            color = if (picked.isEmpty()) color.onSurface.copy(alpha = 0.45f) else color.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 常去的几个地方：表盘缓存、下载、输出目录
            val shortcuts = listOf(
                "表盘缓存" to File("/storage/emulated/0/Android/data/com.mi.health/files/WatchFace"),
                "下载" to File(root, Environment.DIRECTORY_DOWNLOADS),
                "文档" to File(root, Environment.DIRECTORY_DOCUMENTS),
                Storage.OUT_DIR_NAME to Storage.outDir(),
            ).filter { it.second.isDirectory }

            if (shortcuts.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        shortcuts.forEach { (label, dir) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { cur = dir }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 14.sp,
                                    color = color.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = dir.parentFile?.name ?: "",
                                    fontSize = 11.sp,
                                    color = color.onSurface.copy(alpha = 0.4f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 目录
            if (entries.first.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        entries.first.forEach { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { cur = dir }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.width(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = dir.name,
                                    fontSize = 14.sp,
                                    color = color.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 文件：点一下勾上/取消，可以攒着一起导入
            if (entries.second.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        entries.second.forEach { file ->
                            val on = file.absolutePath in picked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        picked = if (on) picked - file.absolutePath else picked + file.absolutePath
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.File,
                                    contentDescription = null,
                                    modifier = Modifier.width(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        fontSize = 14.sp,
                                        fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                                        color = color.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = Storage.formatSize(file.length()) +
                                            (if (FaceFormat.isFace(file)) "" else " · 不认识的文件头"),
                                        fontSize = 11.sp,
                                        color = if (FaceFormat.isFace(file)) {
                                            color.onSurface.copy(alpha = 0.45f)
                                        } else {
                                            color.onSurface.copy(alpha = 0.4f)
                                        },
                                    )
                                }
                                Text(
                                    text = if (on) "已选" else "",
                                    fontSize = 12.sp,
                                    color = color.primary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (entries.first.isEmpty() && entries.second.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (cur.canRead()) {
                            "这个目录是空的，换个地方看看"
                        } else {
                            "读不到这个目录：需要「所有文件访问权限」，去首页或者系统设置里给一下"
                        },
                        fontSize = 12.sp,
                        color = color.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(16.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            Button(
                onClick = { if (picked.isNotEmpty()) onPick(picked.toList()) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (picked.isEmpty()) "先勾选表盘文件" else "导入 ${picked.size} 个")
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 和原版 FilePicker.lookLikeFace 同一套判断：.bin / .rpk / resource，或者文件名里干脆没点。 */
private fun looksLikeFace(file: File): Boolean {
    val n = file.name.lowercase()
    if (n.endsWith(".bin") || n.endsWith(".rpk") || n == "resource" || n == "resource.bin") return true
    return !n.contains(".")
}
