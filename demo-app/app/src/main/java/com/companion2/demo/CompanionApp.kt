package com.companion2.demo

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

@Composable
fun CompanionApp() {
    val navController = rememberNavController()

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
