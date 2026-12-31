package com.handemu.facetool.core

import android.os.Parcel
import java.io.File
import moe.shizuku.server.IUserService

/**
 * Shizuku 用户服务。
 *
 * 注意它不是 Android 的 Service —— Shizuku 会把本类按全类名加载进自己启动的进程
 * （uid 2000，也就是 shell），用无参构造 `newInstance()` 出来直接当 IBinder 用，所以
 * 清单里不能声明 <service>，并且必须有公开无参构造（见 Shizuku-API 的 UserService#create）。
 *
 * 跑在 shell 里意味着它读 /sdcard/Android/data/<别的应用> 不受沙箱限制，也不需要任何输出管道：
 * 直接把表盘复制到 /data/local/tmp 下的中转目录，再通过 Binder 把文件名报回应用。
 */
class PullService : IUserService.Stub() {

    // 只要一个无参构造：Shizuku 先找 (Context) 构造，找不到就退回无参，两者都有才需要都写。
    override fun destroy() {
        // 进程由 Shizuku 管理，这里不用也不该自己退出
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

    /** 服务自己是什么身份：给「通道自测」用，一眼看出是不是 uid 2000。 */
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

            // 只按体积筛，不认扩展名：小米缓存的表盘文件名不一定带 .bin
            val all = src.listFiles()?.filter { it.isFile } ?: emptyList()
            val picked = all.filter { it.length() >= 102_400 }.sortedByDescending { it.lastModified() }
            if (picked.isEmpty()) {
                val maxLen = all.maxOfOrNull { it.length() } ?: 0
                return "ERR:NO_FILE 目录里 ${all.size} 个文件，最大的 $maxLen 字节"
            }

            val copied = StringBuilder()
            for (f in picked) {
                val target = File(dst, f.name)
                runCatching { if (target.exists()) target.delete() }
                val ok = runCatching { f.copyTo(target, overwrite = true) }.isSuccess
                if (!ok || target.length() != f.length()) {
                    return "ERR:复制失败：${f.name}（源 ${f.length()} / 写入 ${target.length()}）"
                }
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
