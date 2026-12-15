package com.companion2.demo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextField
import androidx.compose.material.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(character: Character, onBack: () -> Unit, onOpenMemories: () -> Unit) {
    var message by remember { mutableStateOf("") }
    // Observable list: adding to it recomposes the chat, so sent messages appear immediately.
    val messages = remember {
        mutableStateListOf<Memory>().apply { addAll(CompanionDatabase.getMemories(character.id)) }
    }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(character.name) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = onOpenMemories) {
                    Icon(Icons.Default.DateRange, contentDescription = "Past conversations")
                }
            }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp)
        ) {
            items(messages) { memory ->
                MessageBubble(memory)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                if (message.isNotBlank()) {
                    val text = message
                    message = ""
                    val sent = Memory(character.id, System.currentTimeMillis(), text, isUser = true)
                    CompanionDatabase.addMemory(sent)
                    messages.add(sent)
                    scope.launch {
                        delay(700)
                        val reply = Memory(character.id, System.currentTimeMillis(), replyTo(text), isUser = false)
                        CompanionDatabase.addMemory(reply)
                        messages.add(reply)
                    }
                }
            }) {
                Text("Send")
            }
        }
    }
}

// Canned replies keep the demo offline and free; real AI replies come later through the module.
private fun replyTo(userMessage: String): String = when {
    userMessage.endsWith("?") -> "Good question. I'm still learning, but I like how you think."
    userMessage.length > 60 -> "That's a lot to take in. Tell me more."
    else -> listOf("Tell me more.", "I'm listening.", "Interesting — go on.", "I like talking with you.").random()
}

@Composable
fun MessageBubble(memory: Memory) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = if (memory.isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.widthIn(max = 300.dp),
            backgroundColor = if (memory.isUser) {
                MaterialTheme.colors.primary.copy(alpha = 0.2f)
            } else {
                MaterialTheme.colors.surface
            },
            elevation = 2.dp
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = if (memory.isUser) "You" else "Companion",
                    style = MaterialTheme.typography.subtitle2,
                    color = if (memory.isUser) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface
                )
                Text(text = memory.message)
                Text(
                    text = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(memory.timestamp),
                    style = MaterialTheme.typography.caption
                )
            }
        }
    }
}
