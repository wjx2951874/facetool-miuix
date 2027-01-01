package com.handemu.facetool.core

import android.os.Environment
import java.io.File

data class FaceFile(
    val file: File,
    /** 头部解析结果：拿到表盘自己的名字、ID 和类型。 */
    val info: FaceFormat.Info = FaceFormat.parse(file),
) {
    /** 列表标题：能解析就用表盘名，解析不出来才退回那串哈希文件名。 */
    val name: String get() = info.name ?: file.name
    val fileName: String get() = file.name
    /** 破解过的：头部名称带「已破解」后缀，或者就躺在「已破解」子目录里。 */
    val cracked: Boolean get() = info.name?.trim()?.endsWith("已破解") == true ||
        file.parentFile?.name == Storage.DIR_CRACKED
    val size: Long get() = file.length()
    val time: Long get() = file.lastModified()
}

object Storage {
    const val OUT_DIR_NAME = "A 表盘工具"

    /** 里面分两个抽屉：提出来还没动的、破解完能装的。别再混在一层里。 */
    const val DIR_EXTRACT = "提取"
    const val DIR_CRACKED = "已破解"

    /** 输出目录：/sdcard/A 表盘工具/，和原版一样放在根目录，方便文件管理器直接翻。 */
    fun outDir(): File {
        val base = Environment.getExternalStorageDirectory() ?: File("/sdcard")
        return File(base, OUT_DIR_NAME)
    }

    fun ensureOutDir(): File = outDir().apply { if (!exists()) mkdirs() }

    /** 提取/手动导入的原文件都进这里，一个字节没动。 */
    fun extractDir(): File = File(ensureOutDir(), DIR_EXTRACT).apply { if (!exists()) mkdirs() }

    /** 破解产物进这里，跟原文件分开，翻目录一眼就能分清哪个能装。 */
    fun crackedDir(): File = File(ensureOutDir(), DIR_CRACKED).apply { if (!exists()) mkdirs() }

    /** 根目录 + 两个子目录一起扫，早先平铺在根上的老文件也照样列出来。 */
    fun listFaces(): List<FaceFile> {
        val all = runCatching { outDir().walkTopDown() }.getOrNull() ?: return emptyList()
        return all.filter { it.isFile && it.name.lowercase().endsWith(".bin") }
            .sortedByDescending { it.lastModified() }
            .map { FaceFile(it) }
            .toList()
    }

    /**
     * 把早先平铺在根目录的表盘收进两个子目录：改过的进「已破解」，没动过的进「提取」。
     * 老版本全堆在一起，翻目录分不清哪个能直接装，这里顺手搬一次；搬不动就留在原处。
     */
    fun tidy(): Int {
        val root = ensureOutDir()
        val files = root.listFiles()?.filter { it.isFile && it.name.lowercase().endsWith(".bin") } ?: return 0
        var moved = 0
        files.forEach { f ->
            val cracked = FaceFormat.parse(f).name?.trim()?.endsWith("已破解") == true
            val dest = File(if (cracked) crackedDir() else extractDir(), f.name)
            if (!dest.exists() && f.renameTo(dest)) moved++
        }
        return moved
    }

    /** 清空三个地方的所有文件，子目录本身留着。 */
    fun clear(): Int {
        var n = 0
        listOf(outDir(), File(outDir(), DIR_EXTRACT), File(outDir(), DIR_CRACKED)).forEach { dir ->
            dir.listFiles()?.forEach { if (it.isFile && it.delete()) n++ }
        }
        return n
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.0f KB", bytes / 1024.0)
        else -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    }

    fun formatTime(ms: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return String.format(
            "%02d-%02d %02d:%02d",
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
        )
    }
}
