package com.handemu.facetool.ui

import android.os.Environment
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 应用内文件选择：原版用 FilePicker 这个独立 Activity 实现，这里用 Miuix 重画。
 * - 一键扫常见目录，不用一层层翻（普通用户根本不知道表盘藏哪）
 * - 手动翻目录只作补充，容器目录（/storage/emulated 这种）不给进
 * - 读不到就地把「全盘授权」给了，不用回首页
 */
@Composable
fun PickerScreen(
    allFiles: Boolean,
    onPick: (List<String>) -> Unit,
    onRequestAllFiles: () -> Unit,
    onBack: () -> Unit,
) {
    val color = MiuixTheme.colorScheme
    val scroll = MiuixScrollBehavior()
    val scope = rememberCoroutineScope()
    val root = remember { Environment.getExternalStorageDirectory() ?: File("/sdcard") }

    var cur by remember { mutableStateOf(root) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var scanning by remember { mutableStateOf(false) }
    var scanInfo by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<File>>(emptyList()) }

    val dirs = remember(cur.path) {
        runCatching { cur.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") } }
            .getOrNull()?.sortedBy { it.name.lowercase() } ?: emptyList()
    }
    val files = remember(cur.path) {
        runCatching { cur.listFiles()?.filter { it.isFile } }
            .getOrNull()?.sortedWith(
                compareByDescending<File> { FaceFormat.isFace(it) }.thenBy { it.name.lowercase() }
            ) ?: emptyList()
    }
    val readable = dirs.isNotEmpty() || files.isNotEmpty()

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

            // 一、自动找：这才是主路径，翻目录是兜底
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("自动找表盘", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "把下载、文档、A 表盘工具和小米运动健康的缓存翻一遍，找到的直接勾",
                        fontSize = 12.sp,
                        color = color.onSurface.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (scanning) return@Button
                            scanning = true
                            scanInfo = "正在找…"
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { scanFaces(root) }
                                found = r.first
                                scanning = false
                                scanInfo = if (r.first.isEmpty()) {
                                    "没找到表盘。${r.second}"
                                } else {
                                    "找到 ${r.first.size} 个" + if (r.second.isBlank()) "" else "（${r.second}）"
                                }
                            }
                        },
                        enabled = !scanning,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (scanning) "查找中…" else "扫一遍常见目录")
                    }
                    if (scanInfo.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = scanInfo,
                                fontSize = 12.sp,
                                color = color.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.weight(1f),
                            )
                            if (found.isNotEmpty()) {
                                TextButton(
                                    text = if (found.all { it.absolutePath in picked }) "取消全选" else "全选",
                                    onClick = {
                                        picked = if (found.all { it.absolutePath in picked }) {
                                            picked - found.map { it.absolutePath }.toSet()
                                        } else {
                                            picked + found.map { it.absolutePath }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (found.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        found.forEach { f ->
                            PickRow(
                                file = f,
                                subtitle = f.parentFile?.absolutePath ?: "",
                                selected = f.absolutePath in picked,
                                onToggle = {
                                    picked = if (f.absolutePath in picked) picked - f.absolutePath
                                    else picked + f.absolutePath
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 二、自己翻：路径和两个跳转压成一行
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = cur.absolutePath,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = color.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(text = "上一级", onClick = { stepUp(cur, root)?.let { cur = it } })
                        Spacer(Modifier.width(4.dp))
                        TextButton(text = "根目录", onClick = { cur = root })
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (allFiles) "全盘已授权" else "全盘未授权",
                            fontSize = 11.sp,
                            color = if (allFiles) color.onSurface.copy(alpha = 0.4f) else color.primary,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (picked.isEmpty()) "未选" else "已选 ${picked.size} 个",
                            fontSize = 12.sp,
                            color = if (picked.isEmpty()) color.onSurface.copy(alpha = 0.45f) else color.primary,
                        )
                    }
                }
            }

            val shortcuts = listOf(
                "表盘缓存" to File("/storage/emulated/0/Android/data/com.mi.health/files/WatchFace"),
                "下载" to File(root, Environment.DIRECTORY_DOWNLOADS),
                "文档" to File(root, Environment.DIRECTORY_DOCUMENTS),
                Storage.OUT_DIR_NAME to Storage.outDir(),
            ).filter { it.second.isDirectory }

            Spacer(Modifier.height(12.dp))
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
                                Text(label, fontSize = 14.sp, color = color.onSurface, modifier = Modifier.weight(1f))
                                Text("文件夹", fontSize = 11.sp, color = color.onSurface.copy(alpha = 0.35f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (dirs.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        dirs.forEach { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { cur = dir }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = rememberMiuixIcon(MiuixIcons.Symbol.Folder),
                                    contentDescription = null,
                                    modifier = Modifier.width(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = dir.name,
                                    fontSize = 14.sp,
                                    color = color.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text("文件夹", fontSize = 11.sp, color = color.onSurface.copy(alpha = 0.35f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 文件：表盘能勾，其它灰着（点一下也给不出选择，避免误勾）
            if (files.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        files.forEach { f ->
                            val isFace = FaceFormat.isFace(f)
                            PickRow(
                                file = f,
                                subtitle = Storage.formatSize(f.length()) +
                                    if (isFace) "" else " · 文件头不认识",
                                selected = f.absolutePath in picked,
                                dim = !isFace,
                                onToggle = {
                                    if (isFace) {
                                        picked = if (f.absolutePath in picked) picked - f.absolutePath
                                        else picked + f.absolutePath
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (!readable) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (File("/storage/emulated/0/Android/data").isDirectory) {
                                "这个目录列不出东西，点「上一级」或者用上面的「扫一遍常见目录」"
                            } else {
                                "读不到别的应用目录：需要「所有文件访问权限」"
                            },
                            fontSize = 12.sp,
                            color = color.onSurface.copy(alpha = 0.6f),
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRequestAllFiles, modifier = Modifier.fillMaxWidth()) {
                            Text("去给全盘访问权限")
                        }
                    }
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

@Composable
private fun PickRow(
    file: File,
    subtitle: String,
    selected: Boolean,
    dim: Boolean = false,
    onToggle: () -> Unit,
) {
    val color = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = rememberMiuixIcon(MiuixIcons.Symbol.File), contentDescription = null, modifier = Modifier.width(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = color.onSurface.copy(alpha = if (dim) 0.4f else 1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = color.onSurface.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(text = if (selected) "已选" else "", fontSize = 12.sp, color = color.primary)
    }
}

/** 容器目录（/storage/emulated 这种）列不出东西，直接停在根目录，别让用户困在空白页。 */
private fun stepUp(cur: File, root: File): File? {
    val parent = cur.parentFile ?: return null
    if (parent == cur) return null
    if (parent.absolutePath.length < root.absolutePath.length) return root
    return if (parent == root.parentFile) root else parent
}

/**
 * 一次把常见地方翻完：下载 / 文档 / 输出目录 / 小米运动健康缓存。
 * 返回（找到的表盘, 附加说明）。
 */
private fun scanFaces(root: File): Pair<List<File>, String> {
    val out = LinkedHashMap<String, File>()
    var hit = 0

    fun collect(dir: File, maxDepth: Int, onlyResource: Boolean) {
        if (!dir.isDirectory) return
        hit++
        runCatching {
            for (f in dir.walkTopDown().maxDepth(maxDepth)) {
                if (out.size > 300) break
                if (!f.isFile) continue
                val n = f.name.lowercase()
                val candidate = if (onlyResource) {
                    n == "resource" || n == "resource.bin"
                } else {
                    n.endsWith(".bin") || n.endsWith(".rpk") || n == "resource" || n == "resource.bin"
                }
                if (!candidate) continue
                if (!onlyResource && !FaceFormat.isFace(f)) continue
                out[f.absolutePath] = f
            }
        }
    }

    // 用户自己的地方浅一点，别把整个存储翻穿
    collect(File(root, Environment.DIRECTORY_DOWNLOADS), 2, false)
    collect(File(root, Environment.DIRECTORY_DOCUMENTS), 2, false)
    collect(Storage.outDir(), 2, false)
    // 小米运动健康的缓存：表盘本体是子目录里的 resource
    listOf("com.mi.health", "com.xiaomi.hm.health", "com.xiaomi.wearable").forEach { pkg ->
        collect(File(root, "Android/data/$pkg/files/WatchFace"), 6, true)
        collect(File(root, "Android/data/$pkg/files"), 3, true)
    }

    val note = when {
        hit == 0 -> "这些目录一个都读不到，可能是权限没给全"
        out.isEmpty() -> "翻了 $hit 个目录，里面没有表盘文件"
        else -> ""
    }
    return out.values.sortedByDescending { it.lastModified() } to note
}
