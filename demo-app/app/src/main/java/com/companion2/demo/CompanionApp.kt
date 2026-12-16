package com.companion2.demo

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

@Composable
fun CompanionApp() {
    val navController = rememberNavController()

    // Apply and consume the safe-drawing insets exactly once at the shared root.
    // This clears the camera cutout and system bars for every screen, and prevents
    // any descendant from double-applying the same insets.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        NavHost(navController = navController, startDestination = "characterList") {
            composable("characterList") {
                CharacterListScreen(
                    onCharacterSelected = { character ->
                        navController.navigate("chat/${character.id}")
                    },
                    onCreateCharacter = {
                        navController.navigate("newCharacter")
                    }
                )
            }
            composable("newCharacter") {
                CreateCharacterScreen(onDone = { navController.popBackStack() })
            }
            composable("chat/{characterId}") { backStackEntry ->
                val characterId = backStackEntry.arguments?.getString("characterId") ?: ""
                val character = CompanionDatabase.getCharacter(characterId)
                if (character != null) {
                    ChatScreen(
                        character = character,
                        onBack = { navController.popBackStack() },
                        onOpenMemories = { navController.navigate("memories/$characterId") }
                    )
                }
            }
            composable("memories/{characterId}") { backStackEntry ->
                val characterId = backStackEntry.arguments?.getString("characterId") ?: ""
                val character = CompanionDatabase.getCharacter(characterId)
                if (character != null) {
                    MemoryViewScreen(
                        character = character,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}