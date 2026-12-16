package com.companion2.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.companion2.app.privatechat.PrivateRuntime
import com.companion2.module.ModelPolicy
import com.companion2.module.SessionManager
import com.companion2.module.Turn
import com.companion2.module.VariantRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
fun HomeScreen(
    runtime: PrivateRuntime,
    onOpenGate: () -> Unit,
    onOpenVariants: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var companionName by remember { mutableStateOf<String?>(null) }
    var gateOpen by remember { mutableStateOf(false) }
    var variantCount by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        companionName = runCatching { runtime.intake().stored()?.snapshot?.persona?.name }.getOrNull()
        gateOpen = runCatching { runtime.gate().isOpen(runtime.now()) }.getOrDefault(false)
        variantCount = runCatching { runtime.moduleStore().variants().size }.getOrDefault(0)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Companion 2", style = MaterialTheme.typography.headlineSmall)
        Hint("Your private conversations live only in this app. companion-app shares your companion with you here when you tap Send — nothing is ever sent back to it.")

        SectionTitle("Shared companion")
        if (companionName == null) {
            Hint("No companion shared yet. In companion-app, open the sharing screen and tap Send.")
        } else {
            Hint("Shared companion: $companionName. Use Update in companion-app to replace the stored copy.")
        }

        SectionTitle("18+ gate")
        if (gateOpen) Hint("Unlocked. A fresh confirmation is needed every thirty days.")
        else Hint("Locked. Confirm you are an adult to open the private mode.")
        Button(onClick = onOpenGate, modifier = Modifier.padding(top = 4.dp)) {
            Text(if (gateOpen) "Manage gate" else "Confirm 18+")
        }

        SectionTitle("Variants ($variantCount)")
        Hint("Alternate private personas of your companion. Each has its own encrypted chats and ratings.")
        Button(onClick = onOpenVariants, modifier = Modifier.padding(top = 4.dp)) { Text("Open variants") }

        SectionTitle("Settings")
        Hint("OpenRouter key, system prompt, pinned model and spend caps.")
        Button(onClick = onOpenSettings, modifier = Modifier.padding(top = 4.dp)) { Text("Open settings") }
    }
}

@Composable
fun GateScreen(runtime: PrivateRuntime, onDone: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("18+ gate", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onDone) { Text("Back") }
        }
        Hint("This part of the app is for adults only. Confirm once and it stays open for thirty days; after that a fresh confirmation is required.")
        error?.let { Hint(it) }
        Button(
            onClick = {
                runCatching {
                    val g = runtime.gate()
                    g.confirmAdult()
                    g.isOpen()
                }.onSuccess { open ->
                    if (open) onDone() else error = "Could not unlock"
                }.onFailure { error = it.message ?: "Could not unlock" }
            },
        ) { Text("I am an adult — unlock for 30 days") }
    }
}

@Composable
fun VariantsScreen(
    runtime: PrivateRuntime,
    onBack: () -> Unit,
    onOpenVariant: (Long) -> Unit,
    onOpenGate: () -> Unit,
) {
    val store = remember { runtime.moduleStore() }
    var variants by remember { mutableStateOf(emptyList<VariantRecord>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<VariantRecord?>(null) }
    var gateOpen by remember { mutableStateOf(false) }
    var companionName by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        runCatching { store.variants() }
            .onSuccess { variants = it }
            .onFailure { error = it.message ?: "Could not read variants" }
    }

    LaunchedEffect(Unit) {
        refresh()
        gateOpen = runCatching { runtime.gate().isOpen(runtime.now()) }.getOrDefault(false)
        companionName = runCatching { runtime.intake().stored()?.snapshot?.persona?.name }.getOrNull()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Private variants", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
        if (!gateOpen) {
            Hint("The private mode is locked. Confirm you are an adult first.")
            OutlinedButton(onClick = onOpenGate) { Text("Open 18+ gate") }
        }
        if (companionName == null) {
            Hint("No companion shared yet — tap Send in companion-app's sharing screen.")
        } else {
            Hint("Base companion: $companionName (sent from companion-app).")
        }
        error?.let { Hint(it) }

        variants.forEach { v ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { if (gateOpen) onOpenVariant(v.variantId) }) {
                        Text(v.label.orEmpty().ifBlank { "Variant ${v.variantId}" }, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (gateOpen) "Tap to chat" else "Unlock the gate to chat",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { pendingDelete = v }) { Text("Delete") }
                }
            }
        }
        if (variants.isEmpty()) Hint("No variants yet.")

        SectionTitle("New variant")
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("Label") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            enabled = label.isNotBlank(),
            onClick = {
                runCatching { store.createVariant(label.trim(), runtime.now()) }
                    .onSuccess { label = ""; refresh() }
                    .onFailure { error = it.message ?: "Could not create the variant" }
            },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text("Create") }
    }

    pendingDelete?.let { v ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${v.label.orEmpty().ifBlank { "variant ${v.variantId}" }}?") },
            text = { Text("Its key is shredded — nothing left to read. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { store.deleteVariant(v.variantId) }
                        .onFailure { error = it.message ?: "Could not delete the variant" }
                    pendingDelete = null
                    refresh()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ChatScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit) {
    val store = remember { runtime.moduleStore() }
    val manager = remember(variantId) { runtime.manager(variantId) }
    val scope = rememberCoroutineScope()
    val companionName = remember {
        runCatching { runtime.intake().stored()?.snapshot?.persona?.name }.getOrNull().orEmpty().ifBlank { "Companion" }
    }

    // Defense in depth: the module's own turn() fails closed, but the UI also
    // rechecks the gate at composition and on every reload/send.
    var locked by remember {
        mutableStateOf(!runCatching { runtime.gate().isOpen(runtime.now()) }.getOrDefault(false))
    }
    var variantMissing by remember { mutableStateOf(false) }
    var sessionId by remember { mutableStateOf<Long?>(null) }
    var turns by remember { mutableStateOf(emptyList<Turn>()) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(0) }
    var adult by remember { mutableStateOf(false) }

    fun gateOpen(): Boolean {
        val open = runCatching { runtime.gate().isOpen(runtime.now()) }.getOrDefault(false)
        locked = !open
        return open
    }

    fun reloadTurns(id: Long) {
        if (!gateOpen()) return
        turns = runCatching { store.turns(variantId, id) }.getOrDefault(turns)
    }

    LaunchedEffect(variantId) {
        // Guard: never open/resume a session for a variant that no longer exists.
        val exists = runCatching { store.variant(variantId) != null }.getOrDefault(false)
        if (!exists) {
            variantMissing = true
            return@LaunchedEffect
        }
        if (!gateOpen()) return@LaunchedEffect
        runCatching {
            val open = store.sessions(variantId).lastOrNull { it.endedAt == null }
            open?.id ?: manager.enter()
        }.onSuccess { id ->
            sessionId = id
            reloadTurns(id)
        }.onFailure { error = it.message ?: "Could not open a session" }
    }

    if (variantMissing || locked) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Private chat", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onBack) { Text("Back") }
            }
            Hint(if (variantMissing) "This variant no longer exists." else "The private mode is locked.")
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Private chat", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onBack, enabled = !exiting) { Text("Back") }
        }
        Hint("Private chat with $companionName. Saved only on this phone; nothing here is shared with any other app.")
        error?.let { Hint(it) }

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            turns.forEach { t ->
                val mine = t.role == SessionManager.ROLE_USER
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(if (mine) "You" else companionName, style = MaterialTheme.typography.labelSmall)
                    Text(t.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (turns.isEmpty() && sessionId != null) Hint("Say something to start.")
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                enabled = sessionId != null && !busy && !exiting,
                placeholder = { Text("Message") },
            )
            Button(
                enabled = sessionId != null && !busy && !exiting && input.isNotBlank(),
                onClick = {
                    val id = sessionId ?: return@Button
                    if (!gateOpen()) return@Button
                    val text = input.trim()
                    input = ""
                    busy = true
                    error = null
                    scope.launch {
                        runCatching { manager.turn(id, text) }
                            .onFailure { error = it.message ?: "The model call failed" }
                        reloadTurns(id)
                        busy = false
                    }
                },
                modifier = Modifier.padding(start = 8.dp),
            ) { Text(if (busy) "…" else "Send") }
        }

        SectionTitle("Close this session")
        Hint("How did that feel? Recorded only in this app.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(-1 to "Colder", 0 to "Same", 1 to "Warmer").forEach { (v, label) ->
                FilterChip(
                    selected = step == v,
                    onClick = { step = v },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = adult, onCheckedChange = { adult = it })
            Text("Adult content happened", modifier = Modifier.padding(start = 4.dp))
        }
        Button(
            enabled = sessionId != null && !exiting && !busy,
            onClick = {
                val id = sessionId ?: return@Button
                exiting = true
                error = null
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            manager.exit(id, closenessStep = step, adultEmulated = adult)
                        }
                    }
                    result.onFailure { error = it.message ?: "Could not close the session" }
                    exiting = false
                    if (result.isSuccess) onBack()
                }
            },
        ) { Text(if (exiting) "Closing…" else "Exit") }
    }
}

@Composable
fun SettingsScreen(runtime: PrivateRuntime, onBack: () -> Unit) {
    var hasKey by remember { mutableStateOf(runtime.hasModelKey()) }
    var keyText by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf(runtime.systemPrompt()) }
    var promptText by remember { mutableStateOf(prompt.orEmpty()) }
    var editingPrompt by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val policy = remember { runtime.policy() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
        error?.let { Hint(it) }

        SectionTitle("OpenRouter key")
        Hint("This app uses its own OpenRouter key, separate from companion-app's. It stays on this phone.")
        if (!hasKey) {
            OutlinedTextField(
                value = keyText,
                onValueChange = { keyText = it.trim() },
                label = { Text("OpenRouter key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = keyText.isNotBlank(),
                onClick = {
                    runCatching { runtime.setModelKey(keyText) }
                        .onSuccess { keyText = ""; hasKey = runtime.hasModelKey() }
                        .onFailure { error = it.message ?: "Could not save the key" }
                },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Save key") }
        } else {
            Hint("Key saved on this phone.")
            OutlinedButton(onClick = {
                runCatching { runtime.setModelKey(null) }
                    .onSuccess { hasKey = runtime.hasModelKey() }
                    .onFailure { error = it.message ?: "Could not remove the key" }
            }) { Text("Remove key") }
        }

        SectionTitle("System prompt")
        Hint("session_system.txt — the private voice. Templates: {{persona}}, {{relationship}}, {{memories}}, {{transcript}}, {{history}}.")
        if (editingPrompt) {
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                minLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.padding(top = 8.dp)) {
                Button(
                    enabled = promptText.isNotBlank(),
                    onClick = {
                        runCatching { runtime.saveSystemPrompt(promptText) }
                            .onSuccess { prompt = promptText; editingPrompt = false }
                            .onFailure { error = it.message ?: "Could not save the prompt" }
                    },
                ) { Text("Save prompt") }
                TextButton(
                    onClick = { editingPrompt = false; promptText = prompt.orEmpty() },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("Cancel") }
            }
        } else {
            Hint("System prompt loaded (${prompt?.length ?: 0} characters).")
            OutlinedButton(onClick = { promptText = prompt.orEmpty(); editingPrompt = true }) { Text("Edit prompt") }
        }

        SectionTitle("Pinned model and spend caps")
        Hint("Pinned model: ${policy.pinnedModel} (allowlist: ${policy.allowlist.joinToString()}). Auto-rotation is off; calls go to OpenRouter only.")
        Hint("Per-session cap: \$${policy.perSessionCostCapUsd} (soft limit \$${policy.perSessionSoftLimitUsd}).")
        Hint("Monthly budget cap: \$${policy.monthlyBudgetCapUsd} (soft limit \$${policy.monthlySoftLimitUsd}).")
    }
}

