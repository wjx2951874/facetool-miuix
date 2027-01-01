package com.handemu.facetool

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.handemu.facetool.core.ResumeBus
import com.handemu.facetool.ui.RootApp
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }

    override fun onResume() {
        super.onResume()
        ResumeBus.onResume?.invoke()
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx.applicationContext) }

    // 外观：跟随系统 / 浅色 / 深色。ThemeController 不可变，换模式就重建一个。
    val themeMode = state.themeMode
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val mode = when (themeMode) {
        "light" -> ColorSchemeMode.Light
        "dark" -> ColorSchemeMode.Dark
        else -> ColorSchemeMode.System
    }
    val controller = remember(themeMode) { ThemeController(mode) }

    // 手动切深浅色时状态栏/导航栏图标跟着翻，否则会出现黑的底配黑字
    val activity = ctx as? ComponentActivity
    SideEffect {
        activity?.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ) { dark },
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ) { dark },
        )
    }

    // Miuix 的弹窗/菜单内部会调 NavigationBackHandler，而它们被提升到根 Scaffold 的独立
    // composition，读不到 LocalNavigationEventDispatcherOwner 会直接抛异常闪退。
    // 这里在最外层兜底提供一个空 dispatcher（DemuSteps 已验证的写法）。
    val fallbackDispatcher = remember { NavigationEventDispatcher() }
    val fallbackOwner = remember(fallbackDispatcher) {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = fallbackDispatcher
        }
    }

    MiuixTheme(controller = controller) {
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides fallbackOwner) {
            RootApp(state)
        }
    }
}
