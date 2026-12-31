package com.handemu.facetool.core

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/** shell 层失败标记：把异常原因带回去，别让上层只看到空字符串。 */
const val SHELL_ERR = "__ERR__:"

/**
 * root 通道：Runtime.exec(["su","-c",cmd])。
 * 与 Shizuku 通道执行的命令完全相同——root 只是更稳，并不会多掏到别的东西。
 */
object RootShell {

    /** 真去验证一次 su，而不是只看开关有没有打开（原版只看配置项，没 root 也返回 true）。 */
    fun available(): Boolean = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        if (!p.waitFor(3, TimeUnit.SECONDS)) {
            p.destroy()
            return@runCatching false
        }
        val out = p.inputStream.bufferedReader().use { it.readText() }
        p.exitValue() == 0 && out.contains("uid=0")
    }.getOrDefault(false)

    fun exec(cmd: String, timeoutMs: Long = 20_000): String = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
        readAll(p, timeoutMs)
    }.getOrElse { SHELL_ERR + "root 通道异常：" + (it.message ?: it.javaClass.simpleName) }
}

/** 不借助特权，直接用应用自身 uid 跑 sh（普通模式用，读不到别人家 Android/data）。 */
object LocalShell {
    fun exec(cmd: String, timeoutMs: Long = 20_000): String = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
        readAll(p, timeoutMs)
    }.getOrElse { SHELL_ERR + "shell 异常：" + (it.message ?: it.javaClass.simpleName) }
}

internal fun readAll(p: Process, timeoutMs: Long): String {
    val sb = StringBuilder()
    val reader = Thread {
        runCatching {
            BufferedReader(InputStreamReader(p.inputStream)).use { br ->
                while (true) {
                    val line = br.readLine() ?: break
                    sb.append(line).append('\n')
                }
            }
        }
    }.apply { isDaemon = true; start() }

    if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
        runCatching { p.destroy() }
    }
    reader.join(400)
    return sb.toString()
}
