package com.handemu.facetool.core

import android.content.Context
import android.content.Intent
import android.net.Uri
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

    /** 装没装 Shizuku：pingBinder 失败不代表没装，得问包管理器（manifest 里已声明可见性）。 */
    fun installed(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getPackageInfo("moe.shizuku.manager", 0)
        true
    }.getOrDefault(false)

    /** 拉起来让用户启动服务；拉不动就直接开官网下载页。 */
    fun openManager(ctx: Context) {
        val launched = runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .setClassName("moe.shizuku.manager", "moe.shizuku.manager.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (!launched) openInstallPage(ctx)
    }

    fun openInstallPage(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun request() {
        runCatching { Shizuku.requestPermission(REQ) }
    }

    fun exec(cmd: String, timeoutMs: Long = 20_000): String {
        if (!alive()) return SHELL_ERR + "Shizuku 没在运行（服务没启动）"
        if (!granted()) return SHELL_ERR + "Shizuku 没给授权"
        return try {
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            m.isAccessible = true
            val process = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            val (out, err) = readBoth(process, timeoutMs)
            when {
                // 有输出就照用，stdout 为空时才看 stderr 里的原因
                out.isNotBlank() -> out
                err.isNotBlank() -> SHELL_ERR + "命令没有输出：" + err.trim().take(160)
                else -> SHELL_ERR + "命令没有输出（超时或被拦，试试换 root 模式）"
            }
        } catch (t: Throwable) {
            // InvocationTargetException 里才是真正的原因（比如权限、服务断连）
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            SHELL_ERR + "反射调用失败：" + (cause.message ?: cause.javaClass.simpleName)
        }
    }
}
