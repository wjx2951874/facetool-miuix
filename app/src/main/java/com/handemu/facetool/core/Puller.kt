package com.handemu.facetool.core

import android.content.Context
import java.io.File

/**
 * 提取器：把小米运动健康外部专属目录里的 resource/resource.bin 拷出来。
 *
 * 关键点（和原版一致，但做了三处改进）：
 *  1. 命令加引号并对 `$` 做转义，避免路径里的空格把 shell 拆散；
 *  2. 不依赖 awk/stat 这类在部分机型 toybox 里缺失的命令；
 *  3. 以「临时目录 + 体积过滤 + 原子改名」三步走，避免中途被打断留下半截文件。
 */
object Puller {

    /** 小于 100 KB 的一律当作不是表盘（原版阈值，实测表盘都在 100 KB 以上）。 */
    const val MIN_SIZE = 102_400L

    val CACHE_DIRS = listOf(
        "/storage/emulated/0/Android/data/com.mi.health/files/WatchFace",
        "/sdcard/Android/data/com.mi.health/files/WatchFace",
        "/storage/emulated/0/Android/data/com.xiaomi.hm.health/files/WatchFace",
        "/storage/emulated/0/Android/data/com.xiaomi.wearable/files/WatchFace",
    )

    data class Result(
        val pulled: Int = 0,
        val found: Int = 0,
        val error: String? = null,
    )

    private fun command(dir: String, tmpPath: String): String =
        "if [ -d '$dir' ]; then " +
            "find '$dir' -maxdepth 6 -type f \\( -name 'resource' -o -name 'resource.bin' \\) 2>/dev/null " +
            "| while read f; do " +
            "d=\$(basename \$(dirname \"\$f\")); " +
            "cp -f \"\$f\" '$tmpPath/'\$d.bin && " +
            "touch -r \"\$f\" '$tmpPath/'\$d.bin; " +
            "done; echo PULL_OK; else echo NO_DIR; fi"

    private fun exec(mode: String, cmd: String): String = when (mode) {
        Mode.SHIZUKU -> ShizukuShell.exec(cmd, 25_000)
        Mode.ROOT -> RootShell.exec(cmd, 25_000)
        else -> LocalShell.exec(cmd, 25_000)
    }

    fun pull(ctx: Context, mode: String, onProgress: (String) -> Unit = {}): Result {
        val outDir = Storage.ensureOutDir()
        val tmp = File(ctx.cacheDir, "pull.tmp").apply {
            runCatching { deleteRecursively() }
            mkdirs()
        }
        if (!tmp.isDirectory) return Result(error = "临时目录创建失败")

        var pullOk = false
        var sawNoDir = false
        for (dir in CACHE_DIRS) {
            onProgress("正在扫描：${dir.removePrefix("/storage/emulated/0")}")
            val r = exec(mode, command(dir, tmp.absolutePath))
            if (r.contains("PULL_OK")) pullOk = true
            if (r.contains("NO_DIR")) sawNoDir = true
        }

        if (!pullOk) {
            runCatching { tmp.deleteRecursively() }
            val msg = if (sawNoDir) {
                "没找到小米表盘缓存目录，先在小米运动健康里下载一个表盘"
            } else {
                "命令没跑通，检查授权（Shizuku / root）是否通过"
            }
            return Result(error = msg)
        }

        val candidates = tmp.listFiles()?.filter { it.isFile && it.length() >= MIN_SIZE } ?: emptyList()
        var moved = 0
        candidates.forEach { src ->
            val dst = File(outDir, src.name)
            runCatching {
                if (dst.exists()) dst.delete()
                if (src.renameTo(dst) || runCatching {
                        src.copyTo(dst, overwrite = true)
                        dst.setLastModified(src.lastModified())
                        true
                    }.getOrDefault(false)
                ) {
                    moved++
                }
            }
        }
        val total = outDir.listFiles()?.count { it.isFile && it.name.endsWith(".bin") } ?: moved
        runCatching { tmp.deleteRecursively() }
        return Result(pulled = moved, found = total)
    }

    /** 目录监听用来判断「有没有新文件」的指纹：文件数 + 目录占用量。 */
    fun signature(mode: String): String? {
        val parts = CACHE_DIRS.map { dir ->
            val count = exec(mode, "find '$dir' -type f 2>/dev/null | wc -l").trim()
            val kb = exec(mode, "du -sk '$dir' 2>/dev/null | cut -f1").trim()
            "$dir=${count.ifEmpty { "-" }}/${kb.ifEmpty { "-" }}"
        }
        return parts.joinToString("|").ifBlank { null }
    }
}
