// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.soriful.inaya.notifications.ClipboardWatcher
import com.soriful.inaya.ui.AutomationRoute
import com.soriful.inaya.ui.CallRoute
import com.soriful.inaya.ui.MemoryManagerRoute
import com.soriful.inaya.ui.ReadinessRoute
import com.soriful.inaya.ui.SettingsRoute
import com.soriful.inaya.ui.theme.InayaTheme

class MainActivity : ComponentActivity() {
    private lateinit var clipboardWatcher: ClipboardWatcher

    override fun onResume() {
        super.onResume()
        runCatching { clipboardWatcher.start() }
    }

    override fun onPause() {
        runCatching { clipboardWatcher.stop() }
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clipboardWatcher = ClipboardWatcher(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            InayaTheme {
                InayaNavHost()
            }
        }
    }
}

@Composable
private fun InayaNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "call") {
        composable("call") {
            CallRoute(
                onOpenSettings = { nav.navigate("settings") },
                onOpenMemories = { nav.navigate("memory") }
            )
        }
        composable("settings") {
            SettingsRoute(
                onBack = { nav.popBackStack() },
                onOpenMemories = { nav.navigate("memory") },
                onOpenAutomation = { nav.navigate("automation") },
                onOpenReadiness = { nav.navigate("readiness") }
            )
        }
        composable("memory") {
            MemoryManagerRoute(onBack = { nav.popBackStack() })
        }
        composable("automation") {
            AutomationRoute(
                onBack = { nav.popBackStack() },
                onOpenReadiness = { nav.navigate("readiness") }
            )
        }
        composable("readiness") {
            ReadinessRoute(onBack = { nav.popBackStack() })
        }
    }
}
