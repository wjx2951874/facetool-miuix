package com.handemu.facetool.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import moe.shizuku.server.IUserService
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

    /**
     * 跑一条命令。不再依赖 stdout 管道：让 shell 把结果重定向到文件，应用直接读文件。
     * 走私有外部缓存是为了应用自己一定读得到；写不进去再退 /data/local/tmp。
     */
    fun exec(ctx: Context?, cmd: String, timeoutMs: Long = 25_000): String {
        if (!alive()) return SHELL_ERR + "Shizuku 没在运行（服务没启动）"
        if (!granted()) return SHELL_ERR + "Shizuku 没给授权"

        val primary = ctx?.externalCacheDir?.let { File(it, "cmd.out") }
        val fallback = File("/data/local/tmp/facetool_cmd.out")
        val tried = StringBuilder()

        for (target in listOfNotNull(primary, fallback)) {
            runCatching { target.delete() }
            val wrapped = "(" + cmd + ") > '" + target.absolutePath + "' 2>&1; " +
                "chmod 666 '" + target.absolutePath + "' 2>/dev/null"
            val raw = runQuiet(wrapped, timeoutMs)
            if (raw.startsWith(SHELL_ERR)) {
                tried.append(raw.removePrefix(SHELL_ERR).take(80)).append(" / ")
                continue
            }

            // 等结果文件落盘：远端进程退出和文件可见之间有间隔
            val deadline = System.currentTimeMillis() + 3000
            while (!target.exists() && System.currentTimeMillis() < deadline) {
                Thread.sleep(80)
            }
            if (target.exists()) {
                val text = runCatching { target.readText() }.getOrNull()
                if (text != null) return text
                tried.append("结果文件读不出（权限） / ")
            } else {
                tried.append("结果文件没生成（${target.parent}） / ")
                // stdout 有内容也算数，个别机型重定向会被拦
                if (raw.isNotBlank()) return raw
            }
        }
        return SHELL_ERR + "命令没有产出：" + tried.toString().trimEnd(' ', '/')
    }

    /** 只负责把命令发出去，输出要不要得到都行（真正结果走文件）。 */
    private fun runQuiet(cmd: String, timeoutMs: Long): String = try {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        m.isAccessible = true
        val process = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val (out, err) = readBoth(process, timeoutMs)
        if (out.isNotBlank()) out
        else if (err.isNotBlank()) SHELL_ERR + err.trim()
        else ""
    } catch (t: Throwable) {
        val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
        SHELL_ERR + "反射调用失败：" + (cause.message ?: cause.javaClass.simpleName)
    }
    // ---- 用户服务（推荐路径）----
    // newProcess 在 Android 14+/HyperOS 上经常返回一个无输出的死进程；用户服务是常驻 Binder，
    // 服务进程本身就是 uid 2000 的 shell，读写 Android/data 与中转目录都不受应用沙箱限制。

    /** 最近一次绑定用户服务失败的原因，直接显示到界面上，别再把真实原因吞掉。 */
    @Volatile var lastError: String? = null

    /** 绑定与调用的逐步轨迹：回调有没有来、binder 是不是空、transact 返回什么，一次问清。 */
    private val trace = StringBuilder()

    private fun note(line: String) {
        if (trace.length > 1200) trace.delete(0, trace.length - 800)
        trace.append(line).append(" · ")
    }

    fun traceText(): String = trace.toString().trim().trimEnd('·').trim()

    @Volatile private var serviceBinder: IBinder? = null
    @Volatile private var serviceArgs: Shizuku.UserServiceArgs? = null
    @Volatile private var serviceLatch = CountDownLatch(0)
    @Volatile private var boundCallbacks = 0

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            boundCallbacks++
            serviceBinder = service
            note("回调#${boundCallbacks}：binder=${if (service == null) "空" else "已拿到"}")
            if (service == null) lastError = "Shizuku 回调来了但 binder 是空的（它自己实例化服务失败）"
            serviceLatch.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            serviceBinder = null
            note("服务断开")
        }
    }

    /** 拿到用户服务 Binder；没授权、Shizuku 没启动或绑定超时都返回 null。 */
    fun service(ctx: Context, waitMs: Long = 8_000): IBinder? {
        serviceBinder?.let { if (it.isBinderAlive) return it }
        if (!alive()) { lastError = "Shizuku 服务没启动（pingBinder 失败）"; return null }
        if (!granted()) { lastError = "Shizuku 没给授权"; return null }
        val ver = shizukuVersion()
        if (ver in 0 until 10) {
            lastError = "Shizuku v$ver 太老，用户服务要 API 10 以上"
            return null
        }
        lastError = null
        val args = runCatching {
            serviceArgs ?: Shizuku.UserServiceArgs(
                ComponentName(ctx.packageName, PullService::class.java.name),
            )
                .daemon(false)
                .processNameSuffix("shizuku")
                .version(com.handemu.facetool.BuildConfig.VERSION_CODE)
                .tag("facetool")
                .debuggable(false)
                .also { serviceArgs = it }
        }.getOrElse {
            lastError = "拼 UserServiceArgs 失败：" + (it.message ?: it.javaClass.simpleName)
            return null
        }
        note("api=v$ver 类=${PullService::class.java.name}")

        serviceLatch = CountDownLatch(1)
        // bindUserService 的回调走主线程消息队列，用后台线程直接调容易等不到，统一投到主线程再等
        val posted = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            runCatching { Shizuku.bindUserService(args, serviceConn) }
                .onFailure {
                    val cause = (it as? java.lang.reflect.InvocationTargetException)?.targetException ?: it
                    lastError = "bindUserService 抛错：${cause.javaClass.simpleName}: ${cause.message}"
                    note("bind 抛错")
                }
                .onSuccess { note("bind 调用返回") }
            posted.countDown()
        }
        posted.await(2_000, TimeUnit.MILLISECONDS)

        if (!serviceLatch.await(waitMs, TimeUnit.MILLISECONDS) && lastError == null) {
            lastError = "绑定超时：${waitMs / 1000} 秒内没有 onServiceConnected 回调"
            note("等回调超时")
        }
        return serviceBinder
    }

    /** Shizuku 自己的版本号，用来区分是不是宿主版本太老不支持用户服务。 */
    fun shizukuVersion(): Int = runCatching { Shizuku.getVersion() }.getOrDefault(-1)

    fun releaseService() {
        val args = serviceArgs ?: return
        runCatching { Shizuku.unbindUserService(args, serviceConn, true) }
        serviceBinder = null
    }

    private fun call(ctx: Context, code: Int, body: (Parcel) -> Unit): String? {
        val b = service(ctx)
        if (b == null) {
            if (lastError == null) lastError = "拿不到用户服务 binder"
            return null
        }
        return runCatching {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(IUserService.DESCRIPTOR)
                body(data)
                val ok = b.transact(code, data, reply, 0)
                note("transact($code)=$ok")
                if (!ok) {
                    lastError = "服务拒绝了 transact($code)：服务端不是本应用的用户服务类"
                    return null
                }
                reply.readString()
            } finally {
                data.recycle()
                reply.recycle()
            }
        }.getOrElse {
            lastError = "调用服务异常：${it.javaClass.simpleName}: ${it.message}"
            note("调用异常")
            null
        }
    }

    /** 服务进程自报身份，用来分辨「服务真起来了」和「绑定了个空壳」。 */
    fun serviceId(ctx: Context): String? = call(ctx, PullService.CODE_ID) { }

    /** 让服务自己扫出真实的表盘缓存目录，每行 "目录|文件数|最大字节"。 */
    fun serviceScan(ctx: Context): String? = call(ctx, PullService.CODE_SCAN) { }

    /** 让服务把某个缓存目录里的表盘复制到中转目录，返回 "OK\n名字..." 或 "ERR:..."。 */
    fun servicePull(ctx: Context, srcDir: String, dstDir: String): String? =
        call(ctx, PullService.CODE_PULL) { p ->
            p.writeString(srcDir)
            p.writeString(dstDir)
        }
}
