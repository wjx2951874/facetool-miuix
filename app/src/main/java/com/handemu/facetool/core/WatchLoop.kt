package com.handemu.facetool.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 目录监听：每 3 秒取一次指纹（文件数 + 目录占用量），变化即认为有新表盘落进缓存。
 *
 * 比原版改进的点：原版指纹只有 `find | wc -l` 的文件数，且误把 awk 那行当签名（那行是死代码）；
 * 覆盖同名文件、只追加内容时它不会触发。这里补上了 du -sk 的占用量。
 */
class WatchLoop(
    private val ctx: android.content.Context,
    private val modeProvider: () -> String,
    private val onNew: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private var job: Job? = null
    private var lastSig: String? = null

    val running: Boolean get() = job?.isActive == true

    fun start(scope: CoroutineScope) {
        stop()
        lastSig = null
        job = scope.launch(Dispatchers.IO) {
            var failures = 0
            while (isActive) {
                delay(INTERVAL)
                val mode = modeProvider()
                if (!Mode.canAutoScan(mode)) {
                    onError("普通模式无法监听，先切到 Shizuku 或 Root")
                    break
                }
                val sig = Puller.signature(ctx, mode)
                if (sig == null) {
                    failures++
                    if (failures > 3) {
                        onError("监听命令执行失败，检查授权")
                        break
                    }
                    continue
                }
                failures = 0
                val prev = lastSig
                lastSig = sig
                if (prev != null && prev != sig) onNew()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        lastSig = null
    }

    companion object {
        const val INTERVAL = 3_000L
    }
}
