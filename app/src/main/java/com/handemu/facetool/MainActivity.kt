package com.handemu.facetool

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
    // 跟随系统深浅色；Miuix 的配色由控制器统一下发
    val controller = remember { ThemeController(ColorSchemeMode.System) }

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
            RootApp()
        }
    }
}
