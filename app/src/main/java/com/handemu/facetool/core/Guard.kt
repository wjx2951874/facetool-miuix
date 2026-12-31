package com.handemu.facetool.core

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * 已处理标记：原版就是 `name|len|mtime` 一行一条，存在 `facetool_pulled / sigs` 里。
 * 破解、投递过的表盘会被打上标记，列表里就能分“新提取”和“已处理”。
 */
object Processed {
    private const val SP = "facetool_pulled"
    private const val K = "sigs"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun sig(f: File): String = "${f.name}|${f.length()}|${f.lastModified()}"

    fun all(ctx: Context): Set<String> =
        (sp(ctx).getString(K, "") ?: "")
            .split("\n")
            .filter { it.isNotBlank() }
            .toSet()

    fun isMarked(ctx: Context, f: File): Boolean = all(ctx).contains(sig(f))

    fun mark(ctx: Context, f: File) {
        val set = all(ctx).toMutableSet()
        if (!set.add(sig(f))) return
        sp(ctx).edit().putString(K, set.joinToString("\n")).apply()
    }

    fun reset(ctx: Context) = sp(ctx).edit().remove(K).apply()

    fun count(ctx: Context): Int = all(ctx).size
}

/** 历史：最多 50 条，`time|标题|说明`，跟原版 `facetool_history / items` 一样的存储方式。 */
object History {
    private const val SP = "facetool_history"
    private const val K = "items"
    private const val MAX = 50

    data class Item(val time: Long, val title: String, val detail: String)

    private fun sp(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Item> =
        (sp(ctx).getString(K, "") ?: "")
            .split("\n")
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                if (parts.size < 3) return@mapNotNull null
                Item(parts[0].toLongOrNull() ?: 0L, parts[1], parts[2])
            }

    fun add(ctx: Context, title: String, detail: String) {
        val now = System.currentTimeMillis()
        val list = (listOf(Item(now, title, detail)) + all(ctx)).take(MAX)
        sp(ctx).edit().putString(
            K,
            list.joinToString("\n") { "${it.time}|${it.title}|${it.detail}" },
        ).apply()
    }

    fun clear(ctx: Context) = sp(ctx).edit().remove(K).apply()
}

/** 破解时用的 ID 规则：随机（原版 newId）/ 顺序自增 / 自定义固定值。 */
object Preset {
    const val RANDOM = "random"
    const val SEQ = "seq"
    const val CUSTOM = "custom"

    private const val SP = "facetool_preset"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun rule(ctx: Context): String = sp(ctx).getString("id_rule", RANDOM) ?: RANDOM
    fun setRule(ctx: Context, v: String) = sp(ctx).edit().putString("id_rule", v).apply()

    fun customId(ctx: Context): String = sp(ctx).getString("custom_id", "301234567890") ?: "301234567890"
    fun setCustomId(ctx: Context, v: String) = sp(ctx).edit().putString("custom_id", v).apply()

    fun label(rule: String): String = when (rule) {
        SEQ -> "顺序递增"
        CUSTOM -> "自定义"
        else -> "随机"
    }

    /** 产出本次要写进头部的 12 字节 ID。 */
    fun nextId(ctx: Context, rule: String): String = when (rule) {
        SEQ -> {
            val n = sp(ctx).getInt("seq", 1)
            sp(ctx).edit().putInt("seq", n + 1).apply()
            "30" + (n % 10_000_000_000L).toString().padStart(10, '0')
        }
        CUSTOM -> normalize(customId(ctx))
        else -> FaceCrack.newId()
    }

    /** 规整成 12 位 ASCII：非可见字符剔掉，不够补 0，超了截断。 */
    fun normalize(raw: String): String {
        val cleaned = raw.filter { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' }.take(12)
        return cleaned.padEnd(12, '0')
    }
}

/** 体检：逐个文件看头部有没有问题，再挑出内容完全重复的副本。 */
object Validator {

    /** level：2 错误（能不能用会受影响）1 提醒 0 只是说明 */
    data class Issue(val level: Int, val text: String)

    data class Report(
        val issues: Map<String, List<Issue>> = emptyMap(),
        val dupOf: Map<String, String> = emptyMap(),
        val errors: Int = 0,
        val warns: Int = 0,
        val dupes: Int = 0,
        val scanned: Int = 0,
    )

    fun check(faces: List<FaceFile>): Report {
        val issues = HashMap<String, MutableList<Issue>>()
        val dupOf = HashMap<String, String>()
        var errors = 0
        var warns = 0

        // 内容指纹：大小 + 头尾各 64KB 的 MD5，不到 128KB 的小文件整份算
        val seen = HashMap<String, FaceFile>()
        faces.forEach { face ->
            val path = face.file.absolutePath
            val list = issues.getOrPut(path) { mutableListOf() }

            if (!face.info.valid) {
                list += Issue(2, face.info.error ?: "解析失败，不是表盘")
            } else {
                val id = face.info.id ?: ""
                if (id.length != 12) list += Issue(1, "ID 只有 ${id.length} 字节，应为 12")
                if (face.info.name.isNullOrBlank()) list += Issue(1, "头部没有名称，列表只能显示文件名")
                if (face.info.type !in setOf(5, 7, 46)) {
                    list += Issue(0, "类型 0x${Integer.toHexString(face.info.type)} 原版未定义，一般不影响破解")
                }
            }
            if (face.size < Puller.MIN_SIZE) {
                list += Issue(1, "只有 ${Storage.formatSize(face.size)}，小于 100 KB 阈值")
            }
            if (face.info.valid && face.info.id != null) {
                val fp = fingerprint(face.file)
                val first = seen[fp]
                if (first != null) {
                    dupOf[path] = first.file.absolutePath
                    list += Issue(1, "和「${first.name}」内容完全相同")
                } else {
                    seen[fp] = face
                }
            }

            errors += list.count { it.level == 2 }
            warns += list.count { it.level == 1 }
        }

        return Report(
            issues = issues.filterValues { it.isNotEmpty() },
            dupOf = dupOf,
            errors = errors,
            warns = warns,
            dupes = dupOf.size,
            scanned = faces.size,
        )
    }

    private fun fingerprint(f: File): String = runCatching {
        val md = MessageDigest.getInstance("MD5")
        if (f.length() <= 128 * 1024) {
            f.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
        } else {
            f.inputStream().use { input ->
                val head = ByteArray(64 * 1024)
                input.read(head)
                md.update(head)
            }
            java.io.RandomAccessFile(f, "r").use { raf ->
                val tail = ByteArray(64 * 1024)
                raf.seek(f.length() - 64 * 1024)
                raf.readFully(tail)
                md.update(tail)
            }
        }
        "${f.length()}-" + md.digest().joinToString("") { "%02x".format(it) }
    }.getOrElse { "${f.length()}-${f.name}" }
}
