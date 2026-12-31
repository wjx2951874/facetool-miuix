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
            // 用表盘自己的名字命名：表盘名_已破解<大小%100000>.bin
            // 后缀取大小取模，同一个表盘每次算出来都一样，去重才靠得住。
            val info = FaceFormat.parse(src)
            val base = safeName(info.name ?: src.nameWithoutExtension)
            val dst = File(outDir, "${base}_已破解${src.length() % 100000}.bin")
            // 同名同大小同 mtime 就是没变，跳过不计数
            if (dst.exists() && dst.length() == src.length() && dst.lastModified() == src.lastModified()) {
                return@forEach
            }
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
        // 清掉旧版本留下的哈希名副本：只有当同名的正常副本已经存在时才删，避免误删用户自己的文件
        outDir.listFiles()?.forEach { old ->
            if (!old.name.matches(Regex("[0-9a-f]{16,}\\.bin"))) return@forEach
            val info = FaceFormat.parse(old)
            if (!info.valid || info.name == null) return@forEach
            val target = File(outDir, "${safeName(info.name)}_已破解${old.length() % 100000}.bin")
            if (target.exists() && target.length() == old.length() && target != old) {
                runCatching { old.delete() }
            }
        }

        val total = outDir.listFiles()?.count { it.isFile && it.name.endsWith(".bin") } ?: moved
        runCatching { tmp.deleteRecursively() }
        return Result(pulled = moved, found = total)
    }

    /**
     * 自检用：某个候选目录里有多少个文件。
     * 目录不存在返回 null —— 真机上一眼能看出到底是「没下载表盘」还是「通道没通」。
     */
    fun countFiles(mode: String, dir: String): Int? {
        if (mode == Mode.NORMAL) return null
        val out = exec(mode, "if [ -d '$dir' ]; then find '$dir' -type f 2>/dev/null | wc -l; else echo NO_DIR; fi")
        val last = out.trim().lines().lastOrNull()?.trim().orEmpty()
        if (last.isEmpty() || last.contains("NO_DIR")) return null
        return last.toIntOrNull()
    }

    /** 文件名清洗：表盘名里可能带斜杠、冒号这类字符，留着会导致建不出文件。 */
    private fun safeName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim('.', ' ')
        return if (cleaned.isEmpty()) "表盘" else cleaned.take(40)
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
