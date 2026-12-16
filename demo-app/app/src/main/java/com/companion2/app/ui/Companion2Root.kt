package com.companion2.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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
                    onOpenSessions = { id -> nav.navigate("sessions/$id") },
                    onOpenGate = { nav.navigate("gate") },
                )
            }
            composable(
                route = "chat/{variantId}?sessionId={sessionId}",
                arguments = listOf(
                    navArgument("sessionId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                ),
            ) { entry ->
                val id = entry.arguments?.getString("variantId")?.toLongOrNull() ?: 0L
                val sessionId = entry.arguments?.getLong("sessionId", -1L) ?: -1L
                ChatScreen(
                    runtime = runtime,
                    variantId = id,
                    onBack = { nav.popBackStack() },
                    initialSessionId = sessionId.takeIf { it >= 0 },
                    onOpenSessions = { nav.navigate("sessions/$id") },
                    onOpenCard = { nav.navigate("card/$id") },
                )
            }
            composable("card/{variantId}") { entry ->
                val id = entry.arguments?.getString("variantId")?.toLongOrNull() ?: 0L
                CharacterCardScreen(
                    runtime = runtime,
                    variantId = id,
                    onBack = { nav.popBackStack() },
                )
            }
            composable("sessions/{variantId}") { entry ->
                val id = entry.arguments?.getString("variantId")?.toLongOrNull() ?: 0L
                SessionsScreen(
                    runtime = runtime,
                    variantId = id,
                    onBack = { nav.popBackStack() },
                    onOpenSession = { sid -> nav.navigate("chat/$id?sessionId=$sid") },
                )
            }
            composable("settings") {
                SettingsScreen(runtime = runtime, onBack = { nav.popBackStack() })
            }
        }
    }
}