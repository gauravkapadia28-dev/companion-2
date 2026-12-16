package com.companion2.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.companion2.app.privatechat.PrivateRuntime

@Composable
fun Companion2Root(runtime: PrivateRuntime) {
    val nav = rememberNavController()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        NavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    runtime = runtime,
                    onOpenGate = { nav.navigate("gate") },
                    onOpenVariants = { nav.navigate("variants") },
                    onOpenSettings = { nav.navigate("settings") },
                )
            }
            composable("gate") {
                GateScreen(runtime = runtime, onDone = { nav.popBackStack() })
            }
            composable("variants") {
                VariantsScreen(
                    runtime = runtime,
                    onBack = { nav.popBackStack() },
                    onOpenVariant = { id -> nav.navigate("chat/$id") },
                    onOpenGate = { nav.navigate("gate") },
                )
            }
            composable("chat/{variantId}") { entry ->
                val id = entry.arguments?.getString("variantId")?.toLongOrNull() ?: 0L
                ChatScreen(runtime = runtime, variantId = id, onBack = { nav.popBackStack() })
            }
            composable("settings") {
                SettingsScreen(runtime = runtime, onBack = { nav.popBackStack() })
            }
        }
    }
}
