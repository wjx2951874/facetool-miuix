package com.handemu.facetool.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.handemu.facetool.AppState
import com.handemu.facetool.core.FaceFile
import com.handemu.facetool.core.ResumeBus

/** 应用根：两个页面（首页 / 设置）+ 系统授权回调。 */
@Composable
fun RootApp() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx.applicationContext) }
    var page by remember { mutableStateOf(0) }
    var detail by remember { mutableStateOf<FaceFile?>(null) }
    var picking by remember { mutableStateOf(false) }

    val allFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { state.refreshPermissions() }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> state.importFiles(uris) }

    // 从系统授权页返回时刷新一次，避免用户授权完还得手动点刷新
    DisposableEffect(Unit) {
        ResumeBus.onResume = { state.refreshPermissions() }
        onDispose { ResumeBus.onResume = null }
    }

    val openAllFiles: () -> Unit = {
        val direct = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${ctx.packageName}"),
        )
        val launched = runCatching { allFilesLauncher.launch(direct) }.isSuccess
        if (!launched) {
            runCatching { allFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }

    when {
        // 首次启动直接进引导；已引导过则从设置/首页进来，可以返回
        state.guideOpen -> {
            BackHandler(enabled = state.onboarded) { state.closeGuide() }
            ModeGuideScreen(
                state = state,
                onClose = { state.closeGuide() },
                allowBack = state.onboarded,
            )
        }

        picking -> {
            BackHandler(enabled = true) { picking = false }
            PickerScreen(
                allFiles = state.hasAllFiles,
                onPick = { paths ->
                    picking = false
                    state.importPaths(paths)
                },
                onRequestAllFiles = openAllFiles,
                onBack = { picking = false },
            )
        }

        detail != null -> {
            BackHandler(enabled = true) { detail = null }
            DetailScreen(state = state, face = detail!!, onBack = { detail = null })
        }

        page == 0 -> HomeScreen(
            state = state,
            onOpenSettings = { page = 1 },
            onRequestAllFiles = openAllFiles,
            onImport = { picking = true },
            onImportSystem = { importLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
            onOpenDetail = { detail = it },
        )

        else -> {
            BackHandler(enabled = true) { page = 0 }
            SettingsScreen(state = state, onBack = { page = 0 })
        }
    }
}
