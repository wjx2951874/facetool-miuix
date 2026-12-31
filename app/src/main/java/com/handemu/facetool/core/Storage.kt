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
    val size: Long get() = file.length()
    val time: Long get() = file.lastModified()
}

object Storage {
    const val OUT_DIR_NAME = "A 表盘工具"

    /** 输出目录：/sdcard/A 表盘工具/，和原版一样放在根目录，方便文件管理器直接翻。 */
    fun outDir(): File {
        val base = Environment.getExternalStorageDirectory() ?: File("/sdcard")
        return File(base, OUT_DIR_NAME)
    }

    fun ensureOutDir(): File = outDir().apply { if (!exists()) mkdirs() }

    fun listFaces(): List<FaceFile> {
        val dir = outDir()
        val files = dir.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && it.name.lowercase().endsWith(".bin") }
            .sortedByDescending { it.lastModified() }
            .map { FaceFile(it) }
    }

    fun clear(): Int {
        var n = 0
        outDir().listFiles()?.forEach { if (it.isFile && it.delete()) n++ }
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
