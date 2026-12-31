package com.handemu.facetool.core

import android.content.Context
import android.content.SharedPreferences

/** 运行模式：普通（仅手动导入）/ Shizuku（借 shell 身份）/ Root（su） */
object Mode {
    const val NORMAL = "normal"
    const val SHIZUKU = "shizuku"
    const val ROOT = "root"

    fun label(mode: String): String = when (mode) {
        SHIZUKU -> "Shizuku 模式"
        ROOT -> "Root 模式"
        else -> "普通模式"
    }

    fun canAutoScan(mode: String): Boolean = mode != NORMAL
}

object Prefs {
    private const val NAME = "facetool"

    private fun sp(ctx: Context): SharedPreferences = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun mode(ctx: Context): String = sp(ctx).getString("mode", Mode.NORMAL) ?: Mode.NORMAL
    fun setMode(ctx: Context, v: String) = sp(ctx).edit().putString("mode", v).apply()

    /** 是否已经过完首屏引导 */
    fun onboarded(ctx: Context): Boolean = sp(ctx).getBoolean("onboarded", false)
    fun setOnboarded(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("onboarded", v).apply()

    fun autoWatch(ctx: Context): Boolean = sp(ctx).getBoolean("auto_watch", false)
    fun setAutoWatch(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("auto_watch", v).apply()

    /** 分享目标包名，空串表示系统分享面板 */
    fun target(ctx: Context): String = sp(ctx).getString("target", TARGET_ASTROBOX) ?: TARGET_ASTROBOX
    fun setTarget(ctx: Context, v: String) = sp(ctx).edit().putString("target", v).apply()

    const val TARGET_ASTROBOX = "moe.astralsight.astrobox"
    const val TARGET_WATCHFACE = "tech.pingx.watchface"
    const val TARGET_SYSTEM = ""

    fun targetLabel(pkg: String): String = when (pkg) {
        TARGET_ASTROBOX -> "AstroBox"
        TARGET_WATCHFACE -> "表盘自定义工具"
        else -> "系统分享面板"
    }
}
