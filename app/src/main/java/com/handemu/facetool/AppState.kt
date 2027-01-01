package com.handemu.facetool

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.handemu.facetool.core.FaceCrack
import com.handemu.facetool.core.FaceFormat
import com.handemu.facetool.core.FaceFile
import com.handemu.facetool.core.History
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.Prefs
import com.handemu.facetool.core.Preset
import com.handemu.facetool.core.Processed
import com.handemu.facetool.core.Puller
import com.handemu.facetool.core.RootShell
import com.handemu.facetool.core.Sharing
import com.handemu.facetool.core.ShizukuShell
import com.handemu.facetool.core.Storage
import com.handemu.facetool.core.Validator
import com.handemu.facetool.core.WatchLoop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 全局状态：权限、模式、提取结果、监听开关。UI 只读它、只调它的方法。 */
class AppState(private val ctx: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val watch = WatchLoop(
        ctx = ctx,
        modeProvider = { mode },
        onNew = { scan(auto = true) },
        onError = { msg -> toast(msg); stopWatch() },
    )

    var mode by mutableStateOf(Prefs.mode(ctx))
        private set
    var autoWatch by mutableStateOf(Prefs.autoWatch(ctx))
        private set
    var target by mutableStateOf(Prefs.target(ctx))
        private set
    /** AstroBox / 表盘自定义工具里，当前真正装了、能接文件的那些 */
    var installedTargets by mutableStateOf(Sharing.installedTargets(ctx))
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("还没有提取过")
        private set
    /** 启动那次顺手把根目录里平铺的老文件收进子目录，之后只管读。 */
    var faces by mutableStateOf(run {
        runCatching { Storage.tidy() }
        Storage.listFaces()
    })

    /** 最近一轮提取产出的文件名；列表用它把「本轮」和「历史」分两栏。 */
    var recentNames by mutableStateOf<Set<String>>(emptySet())

    /** 列表当前看哪一栏：true = 本轮，false = 历史。 */
    var showRecent: Boolean by mutableStateOf(true)

    /** 界面外观：system / light / dark，改完立即重画整个 App */
    var themeMode by mutableStateOf(Prefs.themeMode(ctx))
        private set

    fun applyTheme(v: String) {
        themeMode = v
        Prefs.setThemeMode(ctx, v)
    }

    var hasAllFiles by mutableStateOf(Environment.isExternalStorageManager())
        private set
    var shizukuReady by mutableStateOf(ShizukuShell.alive() && ShizukuShell.granted())
        private set
    var shizukuAlive by mutableStateOf(ShizukuShell.alive())
        private set
    var rootAvailable by mutableStateOf(false)
        private set
    var rootChecking by mutableStateOf(false)
        private set
    var watchActive by mutableStateOf(false)
        private set
    var diag by mutableStateOf("")
        private set

    /** 破解用哪套 ID 规则 */
    var idRule by mutableStateOf(Preset.rule(ctx))
        private set
    /** 体检结果：每个文件的问题、重复关系 */
    var report by mutableStateOf(Validator.Report())
        private set
    var processedSigs by mutableStateOf(Processed.all(ctx))
        private set
    var history by mutableStateOf(History.all(ctx))
        private set
    var customId by mutableStateOf(Preset.customId(ctx))
        private set

    /** 首次进入要过一遍引导页；之后可从设置/首页随时回来重选。 */
    var guideOpen by mutableStateOf(!Prefs.onboarded(ctx))
        private set

    val outPath: String get() = Storage.outDir().absolutePath

    /** 是否已经过完首屏引导（决定引导页能不能返回） */
    val onboarded: Boolean get() = Prefs.onboarded(ctx)

    fun openGuide() {
        guideOpen = true
        detectRoot()
    }

    fun closeGuide() {
        guideOpen = false
    }

    /** 真跑一次 su -c id，而不是只看开关——没 root 的机器上按钮要置灰。 */
    fun detectRoot() {
        if (rootChecking) return
        rootChecking = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { RootShell.available() }
            rootAvailable = ok
            rootChecking = false
        }
    }

    fun refreshPermissions() {
        hasAllFiles = Environment.isExternalStorageManager()
        shizukuAlive = ShizukuShell.alive()
        shizukuReady = shizukuAlive && ShizukuShell.granted()
        installedTargets = Sharing.installedTargets(ctx)
        refreshFaces()
    }

    /** 引导页里选模式：只切模式，不关引导——关不关由底部主按钮决定。 */
    fun selectMode(value: String): Boolean {
        if (value == Mode.ROOT && !rootAvailable) {
            toast("没检测到 root，先刷 Magisk / KernelSU")
            return false
        }
        applyMode(value)
        return true
    }

    /** 引导页里点 Shizuku：当场拉起授权弹窗，等它回来。 */
    fun requestShizukuAuth() {
        if (!ShizukuShell.alive()) {
            toast("Shizuku 没在运行，先打开它并用无线调试启动")
            return
        }
        ShizukuShell.request()
        scope.launch {
            repeat(30) {
                kotlinx.coroutines.delay(500)
                val granted = withContext(Dispatchers.IO) { ShizukuShell.alive() && ShizukuShell.granted() }
                if (granted) {
                    // 授权只是「能用」，选不选由用户自己点，不替他决定。
                    shizukuAlive = true
                    shizukuReady = true
                    toast("已授权，点一下把它选上")
                    return@launch
                }
            }
            toast("还没拿到授权，在 Shizuku 里点「允许」后再点一次")
        }
    }

    fun finishGuide() {
        Prefs.setOnboarded(ctx, true)
        guideOpen = false
    }

    /** 自检：把通道身份、存储权限、四个缓存目录、输出目录一次查清，结果留在 diag 里给设置页显示。 */
    fun diagnose() {
        if (busy) return
        busy = true
        diag = "正在自检…"
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                val sb = StringBuilder()
                sb.appendLine("通道：${when (mode) {
                    Mode.ROOT -> if (rootAvailable) "Root 可用" else "Root 不可用（没拿到 su）"
                    Mode.SHIZUKU -> when {
                        shizukuReady -> "Shizuku 已授权"
                        shizukuAlive -> "Shizuku 在跑，但没给授权"
                        else -> "Shizuku 没在跑"
                    }
                    else -> "普通模式（读不到缓存目录）"
                }}")
                if (mode == Mode.SHIZUKU) {
                    val id = ShizukuShell.serviceId(ctx)
                    sb.appendLine(
                        "用户服务：" + (id ?: ("没起来 → " + (ShizukuShell.lastError ?: "未知"))) +
                            "（Shizuku v${ShizukuShell.shizukuVersion()}）",
                    )
                }
                sb.appendLine("通道自测：" + Puller.probe(ctx, mode).trim().replace("\n", " / "))
                sb.appendLine("所有文件访问：${if (hasAllFiles) "已授权" else "未授权（导入文件会失败）"}")
                sb.appendLine()
                sb.appendLine("缓存目录：")
                var anyHit = false
                Puller.CACHE_DIRS.forEach { dir ->
                    val n = Puller.countFiles(ctx, mode, dir)
                    val short = dir.removePrefix("/storage/emulated/0").removePrefix("/sdcard")
                    if (n == null) {
                        sb.appendLine("· $short → 不存在")
                    } else {
                        if (n > 0) anyHit = true
                        sb.appendLine("· $short → $n 个文件")
                    }
                }
                sb.appendLine()
                val out = Storage.outDir()
                val bins = Storage.listFaces().size
                sb.appendLine("输出目录：${out.absolutePath}（$bins 个文件，可写=${out.canWrite()}）")
                sb.appendLine()
                sb.appendLine(
                    when {
                        mode == Mode.NORMAL -> "结论：普通模式只能手动导入。"
                        anyHit -> "结论：找到表盘缓存，可以提取。"
                        else -> "结论：目录里没东西。先在小米运动健康里下载一个表盘，再自检一次。"
                    },
                )
                sb.toString().trim()
            }
            diag = text
            busy = false
        }
    }

    fun refreshFaces() {
        recentNames = Prefs.recent(ctx)
        val all = Storage.listFaces()
        processedSigs = Processed.all(ctx)
        history = History.all(ctx)
        // 指纹要读文件头尾，放到后台算，别在主线程啃几百 KB
        scope.launch {
            val r = withContext(Dispatchers.IO) { Validator.check(all) }
            // 内容完全相同的副本不往列表里放，只留最新那一份
            val visible = all.filter { !r.dupOf.containsKey(it.file.absolutePath) }
            faces = visible
            report = r
        }
    }

    /** 本轮提取出来的那一批（按最近一轮的记录匹配）。 */
    val recentFaces: List<FaceFile>
        get() = faces.filter { it.fileName in recentNames }

    /** 更早提取、或者手动导进来的，统一算历史。 */
    val historyFaces: List<FaceFile>
        get() = faces.filter { it.fileName !in recentNames }

    /** 一键删掉所有重复副本（保留列表里那一份）。 */
    fun cleanDuplicates() {
        val paths = report.dupOf.keys.toList()
        if (paths.isEmpty()) {
            toast("没有重复副本")
            return
        }
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                paths.count { p -> runCatching { java.io.File(p).delete() }.getOrDefault(false) }
            }
            History.add(ctx, "清理重复", "删掉 $n 个副本")
            status = "删掉 $n 个重复副本"
            refreshFaces()
            toast(status)
        }
    }

    /** 列表里的角标：解析失败 / 重复 / 已处理 */
    fun badgeOf(face: FaceFile): String? = when {
        !face.info.valid -> "解析失败"
        processedSigs.contains(Processed.sig(face.file)) -> "已处理"
        else -> null
    }

    fun issuesOf(face: FaceFile): List<Validator.Issue> =
        report.issues[face.file.absolutePath].orEmpty()

    fun duplicateOf(face: FaceFile): FaceFile? {
        val path = report.dupOf[face.file.absolutePath] ?: return null
        return faces.firstOrNull { it.file.absolutePath == path }
    }

    fun applyMode(value: String) {
        mode = value
        Prefs.setMode(ctx, value)
        if (value == Mode.ROOT) {
            scope.launch(Dispatchers.IO) {
                val ok = RootShell.available()
                withContext(Dispatchers.Main) {
                    rootAvailable = ok
                    if (!ok) toast("没检测到 root，先刷 Magisk / KernelSU 再用这个模式")
                }
            }
        } else if (value == Mode.NORMAL) {
            stopWatch()
        }
        if (autoWatch && Mode.canAutoScan(value)) startWatch()
    }

    fun applyAutoWatch(value: Boolean) {
        autoWatch = value
        Prefs.setAutoWatch(ctx, value)
        if (value) startWatch() else stopWatch()
    }

    fun applyTarget(pkg: String) {
        target = pkg
        Prefs.setTarget(ctx, pkg)
    }

    fun requestShizuku() = requestShizukuAuth()

    fun startWatch() {
        if (!Mode.canAutoScan(mode)) {
            toast("普通模式读不到缓存目录，监听没意义")
            autoWatch = false
            Prefs.setAutoWatch(ctx, false)
            return
        }
        watch.start(scope)
        watchActive = true
        status = "监听中：在小米运动健康里下载表盘，我会自动提取"
    }

    fun stopWatch() {
        watch.stop()
        watchActive = false
    }

    fun scan(auto: Boolean = false) {
        if (busy) return
        busy = true
        status = if (auto) "发现新表盘，正在提取…" else "正在提取…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                Puller.pull(ctx, mode) { line ->
                    status = line
                }
            }
            busy = false
            status = when {
                result.error != null -> result.error
                result.pulled > 0 -> "新提取 ${result.pulled} 个，共 ${result.found} 个"
                else -> "没有新表盘（已是最新）"
            }
            refreshFaces()
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                var n = 0
                val dir = Storage.extractDir()
                uris.forEach { uri ->
                    runCatching {
                        val name = queryName(uri) ?: "import_${System.currentTimeMillis()}.bin"
                        val dst = java.io.File(dir, name)
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            dst.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                        }
                        n++
                    }
                }
                n
            }
            status = if (added > 0) "导入 $added 个文件" else "导入失败"
            refreshFaces()
            toast(status)
        }
    }

    /**
     * 应用内选择器挑的文件（绝对路径）导入到输出目录。
     * resource / resource.bin 这种没名字的，用父目录名顶上，和自动提取同一套命名。
     */
    fun importPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        scope.launch {
            var ok = 0
            var noHead = 0
            val names = LinkedHashSet<String>()
            withContext(Dispatchers.IO) {
                val dir = Storage.extractDir()
                paths.forEach { path ->
                    runCatching {
                        val src = java.io.File(path)
                        if (!src.isFile || src.length() == 0L) return@runCatching
                        var base = src.name
                        if (base.equals("resource", true) || base.equals("resource.bin", true)) {
                            base = src.parentFile?.name ?: base
                        }
                        if (!base.lowercase().endsWith(".bin")) base += ".bin"
                        if (!FaceFormat.isFace(src)) noHead++
                        var dst = java.io.File(dir, base)
                        if (dst.exists() && dst.length() != src.length()) {
                            val stem = base.removeSuffix(".bin")
                            var i = 2
                            while (dst.exists()) {
                                dst = java.io.File(dir, "${stem}_$i.bin")
                                i++
                            }
                        }
                        src.copyTo(dst, overwrite = true)
                        dst.setLastModified(src.lastModified())
                        names.add(dst.name)
                        ok++
                    }
                }
            }
            status = buildString {
                append(if (ok > 0) "导入 $ok 个文件" else "没导进去")
                if (noHead > 0) append("，其中 $noHead 个文件头不认识（可能不是表盘）")
            }
            if (names.isNotEmpty()) {
                val keep = recentNames + names
                recentNames = keep
                Prefs.setRecent(ctx, keep)
                showRecent = true
            }
            refreshFaces()
            toast(status)
        }
    }

    /** 破解：只改头部 ID 和名称，产出「表盘名_已破解N.bin」，图片资源不动。 */
    fun crack(face: FaceFile) {
        if (busy) return
        busy = true
        status = "正在破解 ${face.name}…"
        scope.launch {
            val id = Preset.nextId(ctx, idRule)
            val r = withContext(Dispatchers.IO) { FaceCrack.crack(face.file, Storage.crackedDir(), id) }
            busy = false
            status = r.error ?: "已破解：${r.file?.name ?: ""}（ID $id）"
            r.file?.let {
                Processed.mark(ctx, it)
                History.add(ctx, "破解", "${face.name} → ${it.name}")
            }
            refreshFaces()
            toast(status)
        }
    }

    fun share(face: FaceFile, pkg: String = target) {
        status = Sharing.share(ctx, face, pkg)
        History.add(ctx, "投递", "${face.name} → ${Prefs.targetLabel(pkg)}")
        history = History.all(ctx)
        toast(status)
    }

    /** 删除单个表盘（详情页里用，调用方负责二次确认）。 */
    fun deleteFace(face: FaceFile) {
        val ok = runCatching { face.file.delete() }.getOrDefault(false)
        if (ok) History.add(ctx, "删除", face.name)
        status = if (ok) "已删除 ${face.name}" else "删不掉：${face.file.name}"
        refreshFaces()
        toast(status)
    }

    fun applyIdRule(rule: String) {
        idRule = rule
        Preset.setRule(ctx, rule)
    }

    fun applyCustomId(value: String) {
        val normalized = Preset.normalize(value)
        customId = normalized
        Preset.setCustomId(ctx, normalized)
    }

    /** 强制重拉：清掉已处理标记再扫一遍，跟原版 forceRepull 一个意思。 */
    fun repull() {
        Processed.reset(ctx)
        history = History.all(ctx)
        scan()
    }

    fun resetProcessed() {
        Processed.reset(ctx)
        processedSigs = emptySet()
        toast("已清空处理标记")
        refreshFaces()
    }

    fun clearHistory() {
        History.clear(ctx)
        history = emptyList()
        toast("历史已清空")
    }

    fun clearAll() {
        val n = Storage.clear()
        refreshFaces()
        status = "清空了 $n 个文件"
        toast(status)
    }

    fun toast(msg: String) {
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    }

    private fun queryName(uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()
}
