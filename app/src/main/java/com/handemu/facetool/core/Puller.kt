package com.handemu.facetool.core

import android.content.Context
import java.io.File

/**
 * 提取器：把小米运动健康外部专属目录里的 resource/resource.bin 拷出来。
 *
 * 关键点：
 *  1. 命令加引号并对 `$` 做转义，避免路径里的空格把 shell 拆散；
 *  2. 临时目录必须放在 shell 真能写、应用也真能读的地方 —— 原先放在应用私有 cache（/data/user/0/…），
 *     uid 2000 的 Shizuku 根本写不进去，cp 静默失败；现在特权通道统一用 /data/local/tmp/facetool_pull，
 *     拷完 chmod 666，应用按文件名直接读；
 *  3. 通道失败不再吞成空串，带着真实原因回上层。
 */
object Puller {

    /** 小于 100 KB 的一律当作不是表盘（原版阈值，实测表盘都在 100 KB 以上）。 */
    const val MIN_SIZE = 102_400L

    /** 特权通道的中转目录：/data/local/tmp 是 shell 的地盘，其他进程有执行权能按名读。 */
    const val TMP_DIR = "/data/local/tmp/facetool_pull"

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
        "rm -rf '$tmpPath' 2>/dev/null; mkdir -p '$tmpPath' 2>/dev/null; " +
            "if [ -d '$dir' ]; then " +
            "find '$dir' -maxdepth 6 -type f \\( -name 'resource' -o -name 'resource.bin' \\) 2>/dev/null " +
            "| while read f; do " +
            "d=\$(basename \$(dirname \"\$f\")); " +
            "cp -f \"\$f\" '$tmpPath/'\$d.bin 2>/dev/null; " +
            "touch -r \"\$f\" '$tmpPath/'\$d.bin 2>/dev/null; " +
            "done; " +
            "chmod 666 '$tmpPath'/*.bin 2>/dev/null; echo PULL_OK; else echo NO_DIR; fi"

    private fun exec(ctx: Context?, mode: String, cmd: String): String = when (mode) {
        Mode.SHIZUKU -> ShizukuShell.exec(ctx, cmd, 25_000)
        Mode.ROOT -> RootShell.exec(cmd, 25_000)
        else -> LocalShell.exec(cmd, 25_000)
    }

    /** 通道自测：真跑一条命令回来，用于设置页自检时定位「到底是哪一步不通」。 */
    fun probe(ctx: Context?, mode: String): String = when (mode) {
        Mode.NORMAL -> "普通模式不跑命令"
        else -> exec(ctx, mode, "id; echo ---; ls -d '$TMP_DIR' 2>/dev/null || echo 无中转目录")
    }

    fun pull(ctx: Context, mode: String, onProgress: (String) -> Unit = {}): Result {
        val outDir = Storage.ensureOutDir()
        val privileged = mode != Mode.NORMAL
        // root 照原版走应用私有缓存（root 想写哪都行）；Shizuku 的 uid 2000 写不进私有目录，用 shell 的地盘。
        // 普通模式只能写自己缓存，反正也读不到别人家的 Android/data。
        val tmpPath = when (mode) {
            Mode.SHIZUKU -> TMP_DIR
            Mode.ROOT -> File(ctx.cacheDir, "src.tmp").apply { mkdirs() }.absolutePath
            else -> File(ctx.cacheDir, "pull.tmp").apply { mkdirs() }.absolutePath
        }

        // Shizuku 优先走常驻用户服务（uid 2000 的 Binder）：newProcess 那条一次性通道
        // 在 Android 14+/HyperOS 上会返回一个没有任何输出的死进程，重定向文件也救不回来。
        if (mode == Mode.SHIZUKU) {
            val viaService = tryServicePull(ctx, onProgress)
            if (viaService != null) {
                return finishPull(ctx, mode, outDir, viaService.first, viaService.second, onProgress)
            }
            // 服务没起来就别再退到 newProcess 那条 25 秒×4 的命令循环——那只会白等两分钟，
            // 直接把绑定失败的真实原因报出来。
            return Result(
                error = "Shizuku 用户服务没起来：" +
                    (ShizukuShell.lastError ?: "未知原因") +
                    "（v${ShizukuShell.shizukuVersion()}）" +
                    ShizukuShell.traceText().take(220).let { if (it.isEmpty()) "" else "｜$it" },
            )
        }

        var pullOk = false
        var sawNoDir = false
        var fail: String? = null
        for (dir in CACHE_DIRS) {
            onProgress("正在扫描：${dir.removePrefix("/storage/emulated/0")}")
            val raw = exec(ctx, mode, command(dir, tmpPath))
            if (raw.startsWith(SHELL_ERR)) {
                // 一个目录出岔子不代表别的目录也不行，记下来接着扫
                if (fail == null) fail = raw.removePrefix(SHELL_ERR).trim()
                continue
            }
            if (raw.contains("PULL_OK")) pullOk = true
            if (raw.contains("NO_DIR")) sawNoDir = true
        }

        if (!pullOk && fail != null) {
            runCatching { exec(ctx, mode, "rm -rf '$tmpPath'") }
            return Result(error = "通道没跑通：$fail")
        }
        if (!pullOk) {
            return Result(
                error = if (sawNoDir) {
                    "没找到小米表盘缓存目录：先在手机的小米运动健康里下载一个表盘"
                } else {
                    "命令没跑出结果，通道是通的但命令被拦了"
                },
            )
        }

        // 特权通道下应用自己 list 不了 /data/local/tmp，让 shell 把文件名报回来
        val names: List<String> = if (privileged) {
            exec(ctx, mode, "ls -1 '$tmpPath' 2>/dev/null")
                .lines().map { it.trim() }.filter { it.endsWith(".bin") }
        } else {
            File(tmpPath).listFiles()?.map { it.name }?.filter { it.endsWith(".bin") } ?: emptyList()
        }

        // /data/local/tmp 万一被拦（某些机型 SELinux 更紧），换应用外部缓存再试一轮
        var realTmp = tmpPath
        var realNames = names
        if (realNames.isEmpty() && privileged) {
            val alt = (ctx.externalCacheDir ?: File("/sdcard/Android/data/${ctx.packageName}/cache"))
                .let { File(it, "pull.tmp") }
            onProgress("换个中转目录再试一次：${alt.absolutePath}")
            var ok = false
            for (dir in CACHE_DIRS) {
                val raw = exec(ctx, mode, command(dir, alt.absolutePath))
                if (raw.contains("PULL_OK")) ok = true
            }
            if (ok) {
                realTmp = alt.absolutePath
                realNames = exec(ctx, mode, "ls -1 '${alt.absolutePath}' 2>/dev/null")
                    .lines().map { it.trim() }.filter { it.endsWith(".bin") }
            }
        }

        if (realNames.isEmpty()) {
            runCatching { exec(ctx, mode, "rm -rf '$tmpPath'") }
            return Result(error = "缓存目录里没有表盘文件：先在小米运动健康里下载一个表盘")
        }

        return finishPull(ctx, mode, outDir, realTmp, realNames, onProgress)
    }

    /**
     * 自检用：某个候选目录里有多少个文件。
     * 目录不存在返回 null —— 真机上一眼能看出到底是「没下载表盘」还是「通道没通」。
     */
    fun countFiles(ctx: Context?, mode: String, dir: String): Int? {
        if (mode == Mode.NORMAL) return null
        val out = exec(ctx, mode, "if [ -d '$dir' ]; then find '$dir' -type f 2>/dev/null | wc -l; else echo NO_DIR; fi")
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
    fun signature(ctx: Context?, mode: String): String? {
        val parts = CACHE_DIRS.map { dir ->
            val count = exec(ctx, mode, "find '$dir' -type f 2>/dev/null | wc -l").trim()
            val kb = exec(ctx, mode, "du -sk '$dir' 2>/dev/null | cut -f1").trim()
            "$dir=${count.ifEmpty { "-" }}/${kb.ifEmpty { "-" }}"
        }
        return parts.joinToString("|").ifBlank { null }
    }

    /** 把中转目录里的表盘搬进输出目录，返回本轮结果。root / Shizuku 服务两条路最后都走这里。 */
    private fun finishPull(
        ctx: Context,
        mode: String,
        outDir: File,
        realTmp: String,
        realNames: List<String>,
        onProgress: (String) -> Unit,
    ): Result {
        var moved = 0
        val produced = LinkedHashSet<String>()
        realNames.forEach { name ->
            val src = File(realTmp, name)
            if (!src.isFile || src.length() < MIN_SIZE) return@forEach
            // 提取出来先叫表盘名.bin；「已破解」是下一步真改头部之后才加的后缀，
            // 不然还没改就被叫破解版，跟破解产物混在一起分不清。
            val info = FaceFormat.parse(src)
            // 不是表盘就别搬进来：缓存目录里还有别的上百 KB 的文件（老版本会误收成 data.bin）
            if (!info.valid) return@forEach
            val base = safeName(info.name ?: src.nameWithoutExtension)
            val dst = File(outDir, "$base.bin")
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
                    produced.add(dst.name)
                }
            }
        }
        // 中转目录用完就清，别在 /data/local/tmp 留垃圾（服务建的目录是 777，应用自己能删就先自己删）
        if (!runCatching { File(realTmp).deleteRecursively() }.getOrDefault(false)) {
            runCatching { exec(ctx, mode, "rm -rf '$realTmp'") }
        }

        // 清掉以前误收进来的非表盘文件（列表里显示“解析失败”那种）
        outDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".bin", ignoreCase = true) && !FaceFormat.isFace(f)) {
                runCatching { f.delete() }
            }
        }

        // 清掉旧版本留下的哈希名副本：只有当同名的正常副本已经存在时才删，避免误删用户自己的文件
        outDir.listFiles()?.forEach { old ->
            if (!old.name.matches(Regex("[0-9a-f]{16,}\\.bin"))) return@forEach
            val info = FaceFormat.parse(old)
            if (!info.valid || info.name == null) return@forEach
            val target = File(outDir, "${safeName(info.name)}.bin")
            if (target.exists() && target.length() == old.length() && target != old) {
                runCatching { old.delete() }
            }
        }

        if (produced.isNotEmpty()) Prefs.setRecent(ctx, produced)
        val total = outDir.listFiles()?.count { it.isFile && it.name.endsWith(".bin") } ?: moved
        if (moved == 0) {
            return Result(
                pulled = 0,
                found = total,
                error = "找到表盘但没拷出来：${realNames.size} 个文件都在 100 KB 以下，或者中转目录写不进去",
            )
        }
        return Result(pulled = moved, found = total)
    }

    /**
     * 走 Shizuku 用户服务拉一遍。返回 (中转目录, 文件名) ；服务拿不到或没绑定成功返回 null，
     * 让调用方退回到 newProcess 老路。
     */
    private fun tryServicePull(ctx: Context, onProgress: (String) -> Unit): Pair<String, List<String>>? {
        val who = ShizukuShell.serviceId(ctx) ?: run {
            if (ShizukuShell.lastError == null) ShizukuShell.lastError = "Binder 通了但 serviceId 没返回"
            return null
        }
        onProgress("用户服务已就绪：$who")

        // 写死的四个路径在部分机型/ROM 上服务根本看不见，交给服务自己扫 Android/data
        val scanned = ShizukuShell.serviceScan(ctx)
        if (scanned == null || !scanned.startsWith("OK")) {
            ShizukuShell.lastError = (scanned ?: "扫描没返回").removePrefix("ERR:").trim()
            return null
        }
        val dirs = scanned.lines().drop(1).mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size != 3) return@mapNotNull null
            val count = parts[1].toIntOrNull() ?: 0
            val max = parts[2].toLongOrNull() ?: 0L
            ScanHit(parts[0], count, max)
        }
        if (dirs.isEmpty()) {
            ShizukuShell.lastError = "服务没扫到任何 WatchFace 目录"
            return null
        }
        onProgress("扫到 ${dirs.size} 个缓存目录：" + dirs.joinToString("、") { "${it.path.substringAfterLast('/')}(${it.count})" })

        val dst = "/data/local/tmp/facetool_pull"
        val names = LinkedHashSet<String>()
        var err: String? = null
        for (hit in dirs) {
            val raw = ShizukuShell.servicePull(ctx, hit.path, dst) ?: continue
            when {
                raw.startsWith("OK") -> raw.lines().drop(1)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { names.add(it) }
                raw.contains("NO_FILE") -> Unit
                else -> if (err == null) err = raw.removePrefix("ERR:").trim()
            }
        }
        if (names.isEmpty()) {
            ShizukuShell.lastError = if (err != null) {
                "服务复制失败：$err"
            } else {
                "扫到的目录里没有 100 KB 以上的文件：" +
                    dirs.joinToString("、") { "${it.path}(${it.count} 个，最大 ${it.max / 1024} KB)" }
            }
            return null
        }
        return dst to names.toList()
    }

    private data class ScanHit(val path: String, val count: Int, val max: Long)
}
