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
        // 自定义分支必须先消费掉接口标识，否则第一个 readString() 读到的是 DESCRIPTOR
        if (code == CODE_ID || code == CODE_PULL || code == CODE_SCAN) {
            data.enforceInterface(DESCRIPTOR)
        }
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
            CODE_SCAN -> {
                reply?.writeString(scan())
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
     * 自己去找表盘缓存目录：不从写死的四个路径里挑，而是把 Android/data 下所有
     * 名字像小米运动健康的包都翻一遍，再找它们下面的 WatchFace 目录。
     * 每个找到的路径报一行 "目录|文件数|最大字节"，找不到就说清楚是没权限还是没这个包。
     */
    private fun scan(): String {
        val bases = listOf("/storage/emulated/0", "/sdcard", "/storage/self/primary")
        val roots = LinkedHashSet<File>()
        for (b in bases) {
            val dataDir = File(b, "Android/data")
            if (dataDir.isDirectory) roots.add(dataDir)
        }
        if (roots.isEmpty()) {
            return "ERR:看不到 Android/data（uid=" + android.os.Process.myUid() + "）"
        }

        val hits = LinkedHashSet<File>()
        for (root in roots) {
            root.listFiles()?.forEach { pkg ->
                val n = pkg.name.lowercase()
                if (n.contains("health") || n.contains("xiaomi") || n.contains("wearable") ||
                    n.contains("mi.") || n.contains("hm.")
                ) {
                    pkg.walkTopDown().maxDepth(4)
                        .filter { it.isDirectory && it.name.equals("WatchFace", ignoreCase = true) }
                        .forEach { hits.add(it) }
                }
            }
        }
        if (hits.isEmpty()) {
            val pkgs = roots.first().listFiles()?.joinToString(",") { it.name } ?: "（列不出来）"
            return "ERR:Android/data 下没有找到 WatchFace 目录，现有包：" + pkgs.take(400)
        }

        val sb = StringBuilder("OK")
        for (dir in hits) {
            val files = dir.walkTopDown().maxDepth(6)
                .filter { it.isFile && (it.name == "resource" || it.name == "resource.bin" || FaceFormat.isFace(it)) }
                .toList()
            val max = files.maxOfOrNull { it.length() } ?: 0
            sb.append('\n').append(dir.absolutePath).append('|').append(files.size).append('|').append(max)
        }
        return sb.toString()
    }

    /**
     * 把 srcDir 下体积达标的文件复制到 dstDir，权限放开到 644 让应用能读。
     * 返回 "OK\n<文件名>" 或 "ERR:<原因>"，让应用侧能把真实原因显示出来。
     */
    private fun pullInto(srcDir: String, dstDir: String): String {
        return try {
            val src = File(srcDir)
            if (!src.isDirectory) return "ERR:目录不存在：$srcDir"
            val dst = File(dstDir)
            if (!dst.exists() && !dst.mkdirs()) return "ERR:建不了中转目录：$dstDir"
            runCatching { Runtime.getRuntime().exec(arrayOf("chmod", "777", dstDir)).waitFor() }

            // 和原版命令一致：表盘本体是子目录里的 resource / resource.bin，
            // 用父目录名当文件名。只在顶层列文件只会看到杂项（比如 data.bin）。
            val nested = ArrayList<File>()
            src.walkTopDown().maxDepth(6).forEach { f ->
                if (f.isFile && (f.name == "resource" || f.name == "resource.bin")) nested.add(f)
            }
            // 兜底：有些固件直接把表盘平铺在目录里，按文件头魔数认
            if (nested.isEmpty()) {
                src.listFiles()?.filter { it.isFile && FaceFormat.isFace(it) }?.forEach { nested.add(it) }
            }
            if (nested.isEmpty()) {
                val all = src.walkTopDown().maxDepth(6).filter { it.isFile }.toList()
                val max = all.maxOfOrNull { it.length() } ?: 0
                return "ERR:NO_FILE 共 ${all.size} 个文件，最大的 $max 字节，里面没有 resource"
            }

            val copied = StringBuilder()
            for (f in nested) {
                val base = f.parentFile?.name?.takeIf { it.isNotBlank() } ?: f.name
                val target = File(dst, "$base.bin")
                runCatching { if (target.exists()) target.delete() }
                val ok = runCatching { f.copyTo(target, overwrite = true) }.isSuccess
                if (!ok || target.length() != f.length()) {
                    return "ERR:复制失败：${f.absolutePath}（源 ${f.length()} / 写入 ${target.length()}）"
                }
                runCatching { target.setLastModified(f.lastModified()) }
                runCatching { Runtime.getRuntime().exec(arrayOf("chmod", "644", target.absolutePath)).waitFor() }
                copied.append(target.name).append('\n')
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
        const val CODE_SCAN = 2003
    }
}
