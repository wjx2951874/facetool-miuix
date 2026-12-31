package com.handemu.facetool.core

import java.io.File

/**
 * 小米 Vela 表盘的头部解析。
 *
 * 布局是原版 FaceTool.java 里读出来的，各字段偏移一致：
 *  - 0..3   magic，小端 0x1234A55A（字节是 5A A5 34 12）
 *  - 28     类型（5 自定义 / 7 官方 / 46 表盘应用 …）
 *  - 40..51 ID，12 字节 ASCII
 *  - 104..  名称，UTF-8，以 0 结尾，最多 64 字节（整体不超过 168）
 *
 * 只读文件头 200 字节就够，不用把几百 KB 的表盘整个塞进内存。
 */
object FaceFormat {
    const val MAGIC = 0x1234A55A

    /** 头部至少要读到名字末尾（104 + 64）才算完整。 */
    const val MIN_BYTES = 168
    private const val OFF_TYPE = 28
    private const val OFF_ID = 40
    private const val ID_LEN = 12
    private const val OFF_NAME = 104
    private const val OFF_NAME_MAX = 64
    private const val HEAD_BYTES = 200

    data class Info(
        val valid: Boolean,
        val name: String? = null,
        val id: String? = null,
        val type: Int = 0,
        val error: String? = null,
    )

    /** 只看开头 4 字节是不是本格式的魔数：缓存目录里混着的别的大文件就靠它剔掉。 */
    fun isFace(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(4)
            if (input.read(head) != 4) return false
            val magic = (head[0].toInt() and 0xFF) or
                ((head[1].toInt() and 0xFF) shl 8) or
                ((head[2].toInt() and 0xFF) shl 16) or
                ((head[3].toInt() and 0xFF) shl 24)
            magic == MAGIC
        }
    }.getOrDefault(false)

    fun parse(file: File): Info = runCatching {
        val head = ByteArray(HEAD_BYTES)
        val read = file.inputStream().use { it.read(head) }
        if (read < OFF_NAME + OFF_NAME_MAX) {
            return Info(false, error = "文件太小（$read 字节），不是表盘")
        }
        val magic = (head[0].toInt() and 0xFF) or
            ((head[1].toInt() and 0xFF) shl 8) or
            ((head[2].toInt() and 0xFF) shl 16) or
            ((head[3].toInt() and 0xFF) shl 24)
        if (magic != MAGIC) {
            val hex = (0..3).joinToString(" ") { String.format("%02x", head[it]) }
            return Info(false, error = "不是 Vela 表盘（开头是 $hex，应为 5a a5 34 12）")
        }
        val type = head[OFF_TYPE].toInt() and 0xFF
        val id = buildString {
            for (i in 0 until ID_LEN) {
                val c = head[OFF_ID + i].toInt() and 0xFF
                if (c == 0) break
                append(c.toChar())
            }
        }
        var end = OFF_NAME
        while (end < OFF_NAME + OFF_NAME_MAX && head[end].toInt() != 0) end++
        val name = String(head, OFF_NAME, end - OFF_NAME, Charsets.UTF_8).trim()
        Info(valid = true, name = name.ifBlank { null }, id = id, type = type)
    }.getOrElse { Info(false, error = it.message ?: "解析失败") }

    /** 类型翻译成人话，未知类型直接把数值摆出来，不瞎猜。 */
    fun typeLabel(type: Int): String = when (type) {
        5 -> "自定义"
        7 -> "官方"
        46 -> "表盘应用"
        else -> "类型 0x" + Integer.toHexString(type)
    }
}
