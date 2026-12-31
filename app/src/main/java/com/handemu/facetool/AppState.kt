package com.handemu.facetool

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.handemu.facetool.core.FaceFile
import com.handemu.facetool.core.Mode
import com.handemu.facetool.core.Prefs
import com.handemu.facetool.core.Puller
import com.handemu.facetool.core.RootShell
import com.handemu.facetool.core.Sharing
import com.handemu.facetool.core.ShizukuShell
import com.handemu.facetool.core.Storage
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
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("还没有提取过")
        private set
    var faces by mutableStateOf(Storage.listFaces())
        private set
    var hasAllFiles by mutableStateOf(Environment.isExternalStorageManager())
        private set
    var shizukuReady by mutableStateOf(ShizukuShell.alive() && ShizukuShell.granted())
        private set
    var rootAvailable by mutableStateOf(false)
        private set
    var watchActive by mutableStateOf(false)
        private set

    val outPath: String get() = Storage.outDir().absolutePath

    fun refreshPermissions() {
        hasAllFiles = Environment.isExternalStorageManager()
        shizukuReady = ShizukuShell.alive() && ShizukuShell.granted()
        refreshFaces()
    }

    fun refreshFaces() {
        faces = Storage.listFaces()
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

    fun requestShizuku() {
        if (!ShizukuShell.alive()) {
            toast("Shizuku 没在运行，先打开 Shizuku 并用无线调试启动")
            return
        }
        ShizukuShell.request()
        scope.launch {
            kotlinx.coroutines.delay(800)
            withContext(Dispatchers.IO) { ShizukuShell.alive() && ShizukuShell.granted() }
            refreshPermissions()
        }
    }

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
                val dir = Storage.ensureOutDir()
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

    fun share(face: FaceFile) {
        status = Sharing.share(ctx, face, target)
        toast(status)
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
