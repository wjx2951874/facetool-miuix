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
        val (out, err) = readBoth(p, timeoutMs)
        if (out.isNotBlank()) out else SHELL_ERR + "su 没有输出：" + err.trim().take(160)
    }.getOrElse { SHELL_ERR + "root 通道异常：" + (it.message ?: it.javaClass.simpleName) }
}

/** 不借助特权，直接用应用自身 uid 跑 sh（普通模式用，读不到别人家 Android/data）。 */
object LocalShell {
    fun exec(cmd: String, timeoutMs: Long = 20_000): String = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
        val (out, err) = readBoth(p, timeoutMs)
        if (out.isNotBlank()) out else SHELL_ERR + "sh 没有输出：" + err.trim().take(160)
    }.getOrElse { SHELL_ERR + "shell 异常：" + (it.message ?: it.javaClass.simpleName) }
}

/** 同时读 stdout 和 stderr：只读一路，另一路写满缓冲区就会把进程堵死。 */
internal fun readBoth(p: Process, timeoutMs: Long): Pair<String, String> {
    val out = StringBuilder()
    val err = StringBuilder()
    fun pump(stream: java.io.InputStream, into: StringBuilder) {
        Thread {
            runCatching {
                BufferedReader(InputStreamReader(stream)).use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        into.append(line).append('\n')
                    }
                }
            }
        }.apply { isDaemon = true; start() }
    }
    pump(p.inputStream, out)
    pump(p.errorStream, err)

    val exited = runCatching { p.waitFor(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
    if (!exited) runCatching { p.destroy() }
    Thread.sleep(120)
    return out.toString() to err.toString()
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
