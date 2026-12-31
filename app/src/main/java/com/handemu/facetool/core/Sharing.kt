package com.handemu.facetool.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * 分享/投递：本应用自己不装表。
 * 把 .bin 复制进系统下载目录（MediaStore），再以 SEND intent 交给 AstroBox 或表盘自定义工具。
 * 走 MediaStore 是为了绕开「应用私有文件不能直接给别的应用读」的限制。
 */
object Sharing {

    /** 目标应用在不在，并且真能收 octet-stream（有的包在但没注册 SEND）。 */
    fun canReceive(ctx: Context, pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        val pm = ctx.packageManager
        val installed = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        if (!installed) return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            setPackage(pkg)
        }
        return pm.queryIntentActivities(intent, 0).isNotEmpty()
    }

    /** 两个可以接表的工具里，当前装了哪个就返回哪个（按固定顺序）。 */
    fun installedTargets(ctx: Context): List<String> =
        listOf(Prefs.TARGET_ASTROBOX, Prefs.TARGET_WATCHFACE).filter { canReceive(ctx, it) }

    fun share(ctx: Context, face: FaceFile, targetPkg: String): String {
        val uri = runCatching { insertToDownload(ctx, face.file) }.getOrNull()
            ?: return "准备文件失败，请检查存储权限"

        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (targetPkg.isNotEmpty()) setPackage(targetPkg)
        }

        val label = Prefs.targetLabel(targetPkg)
        return runCatching {
            if (targetPkg.isEmpty()) {
                ctx.startActivity(Intent.createChooser(send, "发送表盘").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                ctx.startActivity(send)
            }
            if (targetPkg.isEmpty()) "已打开系统分享面板" else "已发送给 $label：${face.name}"
        }.getOrElse {
            // 目标应用没装：退回打开它的入口页，而不是静默失败
            if (targetPkg.isNotEmpty()) {
                val launch = runCatching { ctx.packageManager.getLaunchIntentForPackage(targetPkg) }.getOrNull()
                if (launch != null) {
                    runCatching {
                        ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    return "没找到分享入口，已打开 $label，文件在 ${Storage.OUT_DIR_NAME}/ 里"
                }
                return "没装 $label"
            }
            "发送失败，文件在 ${Storage.OUT_DIR_NAME}/ 里"
        }
    }

    private fun insertToDownload(ctx: Context, file: File): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/${Storage.OUT_DIR_NAME}",
            )
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
        } ?: return null
        return uri
    }
}
