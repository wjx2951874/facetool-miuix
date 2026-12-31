package com.handemu.facetool.core

import java.io.File
import java.security.SecureRandom

/**
 * 破解：只改表盘头部的两个字段，图片资源一个字节都不动。
 *
 *  - 偏移 40 的 12 字节 ID 换成新的（"30" + 10 位随机数字，跟原版 newId() 一致）
 *  - 偏移 104 的名称追加「已破解」，UTF-8 不超过 64 字节，超了就截断
 *
 * 改完之后在 AstroBox / 表盘自定义工具眼里它就是另一个表盘，可以直接装、可以再编辑。
 */
object FaceCrack {
    private val rnd = SecureRandom()

    data class Result(val file: File? = null, val error: String? = null)

    fun newId(): String = buildString {
        append("30")
        repeat(10) { append(rnd.nextInt(10)) }
    }

    /** [id] 由 Preset 按当前规则给出：随机 / 顺序 / 自定义。 */
    fun crack(src: File, outDir: File, id: String = newId()): Result {
        val info = FaceFormat.parse(src)
        if (!info.valid) return Result(error = info.error ?: "不是表盘，没法破解")

        val bytes = runCatching { src.readBytes() }.getOrNull()
            ?: return Result(error = "读不出来：${src.name}")
        if (bytes.size < FaceFormat.MIN_BYTES) return Result(error = "文件太小，不是完整表盘")

        val patched = bytes.copyOf()
        // ID：12 字节 ASCII，写不满的部分补 0
        val idBytes = id.toByteArray(Charsets.US_ASCII)
        for (i in 0 until 12) {
            patched[40 + i] = if (i < idBytes.size) idBytes[i] else 0
        }

        // 名称：原名去掉旧的「已破解」再追加，保证不会越加越长
        val base = baseName(info.name ?: src.nameWithoutExtension)
        var name = base + "已破解"
        var nameBytes = name.toByteArray(Charsets.UTF_8)
        if (nameBytes.size > 64) {
            name = truncateUtf8(base, 64 - "已破解".toByteArray(Charsets.UTF_8).size) + "已破解"
            nameBytes = name.toByteArray(Charsets.UTF_8)
            if (nameBytes.size > 64) return Result(error = "名称太长，塞不进 64 字节")
        }
        for (i in 0 until 64) {
            patched[104 + i] = if (i < nameBytes.size) nameBytes[i] else 0
        }

        val target = File(outDir, "${safeFileName(base)}_已破解${bytes.size % 100000}.bin")
        return runCatching {
            if (target.exists()) target.delete()
            target.writeBytes(patched)
            target.setLastModified(src.lastModified())
            Result(file = target)
        }.getOrElse { Result(error = it.message ?: "写入失败") }
    }

    /** 去掉结尾可能已经存在的「已破解」，避免变成「名字已破解已破解」。 */
    private fun baseName(raw: String): String {
        var s = raw.trim()
        while (s.endsWith("已破解")) s = s.removeSuffix("已破解").trim()
        return s.ifEmpty { "表盘" }
    }

    /** 按 UTF-8 字节数截断，不把汉字截成半个。 */
    private fun truncateUtf8(s: String, maxBytes: Int): String {
        var bytes = 0
        val sb = StringBuilder()
        for (c in s) {
            val len = c.toString().toByteArray(Charsets.UTF_8).size
            if (bytes + len > maxBytes) break
            bytes += len
            sb.append(c)
        }
        return sb.toString()
    }

    /** 文件名里不能有的字符换成下划线，长度兜住。 */
    private fun safeFileName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim('.', ' ')
        return if (cleaned.isEmpty()) "表盘" else cleaned.take(40)
    }
}
