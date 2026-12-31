package com.handemu.facetool.core

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import java.io.File
import moe.shizuku.server.IUserService

/**
 * Shizuku 用户服务：由 Shizuku 以 shell（uid 2000）身份拉起，跑在 :shizuku 独立进程里。
 *
 * 这是替代 `Shizuku.newProcess` 的方案——那条一次性反射接口在 Android 14+/HyperOS 上
 * 经常拿回一个没有任何输出的死进程。用户服务是常驻的 Binder，服务进程本身就是 shell，
 * 文件权限问题、stdout 管道问题都绕过去了：它直接把表盘复制到 /data/local/tmp 下的中转目录，
 * 再把文件名通过 Binder 报回来，应用按名字去读那几份 644 文件。
 */
class PullService : Service() {

    override fun onBind(intent: Intent?): IBinder = FaceBinder()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    private inner class FaceBinder : IUserService.Stub() {

        override fun destroy() {
            runCatching { stopSelf() }
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                CODE_ID -> {
                    reply?.writeString(describeSelf())
                    return true
                }
                CODE_PULL -> {
                    val src = data.readString().orEmpty()
                    val dst = data.readString().orEmpty()
                    reply?.writeString(pullInto(src, dst))
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    /** 服务自己是什么身份：给界面上的「通道自测」用，一眼看出是不是 uid 2000。 */
    private fun describeSelf(): String {
        val uid = android.os.Process.myUid()
        val name = System.getProperty("user.name") ?: ""
        return "user-service pid=${android.os.Process.myPid()} uid=$uid name=$name"
    }

    /**
     * 把 srcDir 下体积达标的 .bin 复制到 dstDir，权限放开到 644 让应用能读。
     * 返回 "OK\n<文件名>" 或 "ERR:<原因>"，让应用侧能把真实原因显示出来。
     */
    private fun pullInto(srcDir: String, dstDir: String): String {
        return try {
            val src = File(srcDir)
            if (!src.isDirectory) return "ERR:目录不存在：$srcDir"
            val dst = File(dstDir)
            if (!dst.exists() && !dst.mkdirs()) return "ERR:建不了中转目录：$dstDir"
            runCatching { Runtime.getRuntime().exec(arrayOf("chmod", "777", dstDir)).waitFor() }

            val picked = src.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".bin", ignoreCase = true) && it.length() >= 102_400 }
                ?.sortedByDescending { it.lastModified() }
                ?: emptyList()
            if (picked.isEmpty()) return "ERR:NO_FILE"

            val copied = StringBuilder()
            for (f in picked) {
                val target = File(dst, f.name)
                runCatching { if (target.exists()) target.delete() }
                val ok = runCatching { f.copyTo(target, overwrite = true) }.isSuccess
                if (!ok || target.length() != f.length()) {
                    return "ERR:复制失败：${f.name}（长度 ${f.length()} / 写入 ${target.length()}）"
                }
                target.setReadable(true, false)
                runCatching { Runtime.getRuntime().exec(arrayOf("chmod", "644", target.absolutePath)).waitFor() }
                copied.append(f.name).append('\n')
            }
            "OK\n" + copied.toString().trimEnd('\n')
        } catch (t: Throwable) {
            "ERR:" + (t.message ?: t.javaClass.simpleName)
        }
    }

    companion object {
        /** 与 IUserService.destroy() 的 transaction code（1）错开，避免和 aidl 生成的桩打架。 */
        const val CODE_ID = 2001
        const val CODE_PULL = 2002
    }
}
