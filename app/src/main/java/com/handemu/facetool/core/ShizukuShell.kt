package com.handemu.facetool.core

import rikka.shizuku.Shizuku

/**
 * Shizuku 通道：反射调用 Shizuku.newProcess(["sh","-c",cmd])，
 * 拿到的是 shell 用户（uid 2000）身份 —— 能读 /sdcard/Android/data/<别的应用>，
 * 读不了 /data/data/<别的应用>（那是应用 uid + SELinux 域隔离的地盘）。
 */
object ShizukuShell {
    const val REQ = 4001

    fun alive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun granted(): Boolean = runCatching { Shizuku.checkSelfPermission() == 0 }.getOrDefault(false)

    fun request() {
        runCatching { Shizuku.requestPermission(REQ) }
    }

    fun exec(cmd: String, timeoutMs: Long = 20_000): String = runCatching {
        if (!alive() || !granted()) return ""
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        m.isAccessible = true
        val process = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        readAll(process, timeoutMs)
    }.getOrDefault("")
}
