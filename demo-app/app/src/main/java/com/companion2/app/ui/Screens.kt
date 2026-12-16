package com.companion2.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.companion2.app.privatechat.PrivateRuntime
import com.companion2.module.ModelException
import com.companion2.module.ModelPolicy
import com.companion2.module.SessionManager
import com.companion2.module.SessionRecord
import com.companion2.module.SpendLevel
import com.companion2.module.SpendStatus
import com.companion2.module.Turn
import com.companion2.module.VariantRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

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
private fun LabelledLine(label: String, value: String?) {
    val v = value?.trim().orEmpty()
    if (v.isNotBlank()) {
        Text(
            "$label: $v",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

private fun humanModelError(e: Throwable): String {
    val me = e as? ModelException
    if (me != null) {
        when {
            me.reason == "unauthorized" -> return "OpenRouter rejected the key"
            me.reason == "rate_limited" -> return "Rate limited — try again shortly"
            me.reason == "server_error" || me.status >= 500 -> return "OpenRouter error — try again"
            me.reason == "no_message_content" -> return "Empty reply from the model"
        }
    }
    return e.message?.trim()?.take(120)?.ifBlank { "Something went wrong" } ?: "Something went wrong"
}

@Composable
fun CharacterCardScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit) {
    val snapshot = remember {
        runCatching { runtime.intake().stored()?.snapshot }.getOrNull()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Character", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
        if (snapshot == null) {
            Hint("No companion shared yet.")
            return@Column
        }
        val persona = snapshot.persona
        val relationship = snapshot.relationship
        val name = persona.name.orEmpty().ifBlank { "Companion" }
        val monogram = name.trim().firstOrNull()?.uppercase() ?: "C"

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    monogram,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(name, style = MaterialTheme.typography.headlineSmall)
        }
        Hint("${persona.relationship.orEmpty()} · ${persona.stage.orEmpty()}")

        LabelledLine("Personality", persona.personality)
        LabelledLine("Values", persona.values)
        LabelledLine("Interests", persona.interests)
        LabelledLine("Voice notes", persona.voiceNotes)

        SectionTitle("Relationship")
        Hint("warmth ${relationship.warmth} · trust ${relationship.trust} · ${relationship.stage.orEmpty()}")
        val notes = relationship.notes?.trim().orEmpty()
        if (notes.isNotBlank()) Hint(notes)

        SectionTitle("Memories")
        if (snapshot.memories.isEmpty()) {
            Hint("No memories yet.")
        } else {
            snapshot.memories.forEach { m ->
                Text(
                    "- ${m.text}  (${m.kind})",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }

        val transcriptCount = runCatching {
            val t: Any? = snapshot.recentTranscript
            when (t) {
                null -> 0
                is String -> t.length
                is Collection<*> -> t.size
                else -> 0
            }
        }.getOrDefault(0)
        Hint("Recent transcript: $transcriptCount characters")
    }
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
    onOpenSessions: (Long) -> Unit,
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
                    TextButton(onClick = { onOpenSessions(v.variantId) }) { Text("Chats") }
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

private fun formatTurnTime(at: Long): String =
    runCatching { SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(at)) }.getOrDefault("")

private fun formatSessionDate(at: Long): String =
    runCatching { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(java.util.Date(at)) }.getOrDefault("")

@Composable
private fun BubbleActions(
    mine: Boolean,
    showRegenerate: Boolean,
    readOnly: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRegenerate: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = onCopy,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) { Text("Copy", style = MaterialTheme.typography.labelSmall) }
        if (!readOnly) {
            if (mine) {
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("Edit", style = MaterialTheme.typography.labelSmall) }
            }
            TextButton(
                onClick = onDelete,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) { Text("Delete", style = MaterialTheme.typography.labelSmall) }
            if (showRegenerate) {
                TextButton(
                    onClick = onRegenerate,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("Regenerate", style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
private fun UserBubble(
    text: String,
    time: String,
    showActions: Boolean,
    readOnly: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.fillMaxWidth(0.85f),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Text(
                time,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (showActions) {
                BubbleActions(
                    mine = true,
                    showRegenerate = false,
                    readOnly = readOnly,
                    onCopy = onCopy,
                    onEdit = onEdit,
                    onDelete = onDelete,
                    onRegenerate = {},
                )
            }
        }
    }
}

@Composable
private fun CompanionBubble(
    text: String,
    name: String,
    monogram: String,
    time: String?,
    showActions: Boolean,
    showRegenerate: Boolean,
    readOnly: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRegenerate: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                monogram,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            if (time != null) {
                Text(
                    time,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (showActions) {
                BubbleActions(
                    mine = false,
                    showRegenerate = showRegenerate,
                    readOnly = readOnly,
                    onCopy = onCopy,
                    onEdit = onEdit,
                    onDelete = onDelete,
                    onRegenerate = onRegenerate,
                )
            }
        }
    }
}

@Composable
fun ChatScreen(
    runtime: PrivateRuntime,
    variantId: Long,
    onBack: () -> Unit,
    initialSessionId: Long? = null,
    onOpenSessions: (() -> Unit)? = null,
    onOpenCard: (() -> Unit)? = null,
) {
    val store = remember { runtime.moduleStore() }
    val manager = remember(variantId) { runtime.manager(variantId) }
    val scope = rememberCoroutineScope()
    val companionName = remember {
        runCatching { runtime.intake().stored()?.snapshot?.persona?.name }.getOrNull().orEmpty().ifBlank { "Companion" }
    }
    val monogram = remember(companionName) {
        companionName.trim().firstOrNull()?.uppercase() ?: "C"
    }
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    // Defense in depth: the module's own turn() fails closed, but the UI also
    // rechecks the gate at composition and on every reload/send.
    var locked by remember {
        mutableStateOf(!runCatching { runtime.gate().isOpen(runtime.now()) }.getOrDefault(false))
    }
    var variantMissing by remember { mutableStateOf(false) }
    var sessionId by remember { mutableStateOf<Long?>(null) }
    var readOnly by remember { mutableStateOf(false) }
    var turns by remember { mutableStateOf(emptyList<Turn>()) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(0) }
    var adult by remember { mutableStateOf(false) }
    var editingTurn by remember { mutableStateOf<Turn?>(null) }
    var editText by remember { mutableStateOf("") }
    var deletingTurn by remember { mutableStateOf<Turn?>(null) }
    var spend by remember { mutableStateOf<SpendStatus?>(null) }
    var unknownCost by remember { mutableStateOf(false) }

    val softExceeded = spend?.let {
        it.sessionLevel == SpendLevel.SOFT_EXCEEDED || it.monthLevel == SpendLevel.SOFT_EXCEEDED
    } ?: false
    val hardExceeded = spend?.let {
        it.sessionLevel == SpendLevel.HARD_EXCEEDED || it.monthLevel == SpendLevel.HARD_EXCEEDED
    } ?: false

    fun gateOpen(): Boolean {
        val open = runCatching { runtime.gate().isOpen(runtime.now()) }.getOrDefault(false)
        locked = !open
        return open
    }

    fun reloadTurns(id: Long) {
        if (!gateOpen()) return
        turns = runCatching { store.turns(variantId, id) }.getOrDefault(turns)
        spend = runCatching { manager.spendStatus(id, runtime.now()) }.getOrNull()
        unknownCost = runCatching {
            store.get(variantId, SessionManager.sessionUnknownKey(id)) != null
        }.getOrDefault(false)
    }

    LaunchedEffect(variantId, initialSessionId) {
        // Guard: never open/resume a session for a variant that no longer exists.
        val exists = runCatching { store.variant(variantId) != null }.getOrDefault(false)
        if (!exists) {
            variantMissing = true
            return@LaunchedEffect
        }
        if (!gateOpen()) return@LaunchedEffect
        if (initialSessionId != null) {
            // Opening an existing chat from the sessions list: never enter() or greet.
            val id = initialSessionId
            sessionId = id
            readOnly = runCatching { store.session(variantId, id)?.endedAt != null }.getOrDefault(false)
            reloadTurns(id)
            return@LaunchedEffect
        }
        val opened = runCatching {
            val open = store.sessions(variantId).lastOrNull { it.endedAt == null }
            open?.id ?: manager.enter()
        }
        opened.onFailure { error = it.message ?: "Could not open a session" }
        val id = opened.getOrNull() ?: return@LaunchedEffect
        sessionId = id
        reloadTurns(id)
        if (turns.isEmpty() && !readOnly) {
            val greeting = runCatching { manager.ensureGreeting(id) }.getOrNull()
            if (greeting != null) reloadTurns(id)
        }
    }

    LaunchedEffect(turns.size, busy) {
        val total = turns.size + if (busy) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    if (variantMissing || locked) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Private chat", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (onOpenCard != null && !variantMissing) {
                    OutlinedButton(onClick = onOpenCard, enabled = !exiting) { Text("Card") }
                    Spacer(Modifier.width(8.dp))
                }
                if (onOpenSessions != null && !variantMissing) {
                    OutlinedButton(onClick = onOpenSessions, enabled = !exiting) { Text("Chats") }
                    Spacer(Modifier.width(8.dp))
                }
                OutlinedButton(onClick = onBack) { Text("Back") }
            }
            Hint(if (variantMissing) "This variant no longer exists." else "The private mode is locked.")
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Private chat", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (onOpenCard != null) {
                OutlinedButton(onClick = onOpenCard, enabled = !exiting) { Text("Card") }
                Spacer(Modifier.width(8.dp))
            }
            if (onOpenSessions != null) {
                OutlinedButton(onClick = onOpenSessions, enabled = !exiting) { Text("Chats") }
                Spacer(Modifier.width(8.dp))
            }
            OutlinedButton(onClick = onBack, enabled = !exiting) { Text("Back") }
        }
        Hint("Private chat with $companionName. Saved only on this phone; nothing here is shared with any other app.")
        if (readOnly) Hint("Read-only chat.")
        error?.let { Hint(it) }
        if (softExceeded) Hint("Nearing the spend limit.")
        if (hardExceeded) Hint("Spend cap reached — sending is disabled.")
        if (unknownCost) {
            Hint("Spend for this chat is unaccounted — further turns are refused.")
            TextButton(onClick = {
                val id = sessionId ?: return@TextButton
                runCatching { manager.clearUnknownCost(id) }
                reloadTurns(id)
            }) { Text("Clear unaccounted cost") }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (turns.isEmpty() && sessionId != null && !busy) {
                item { Hint("Say something to start.") }
            }
            itemsIndexed(turns, key = { _, t -> t.id }) { index, t ->
                val mine = t.role == SessionManager.ROLE_USER
                val isLast = index == turns.lastIndex
                val showActions = sessionId != null && !exiting && !busy
                val time = formatTurnTime(t.at)
                if (mine) {
                    UserBubble(
                        text = t.text,
                        time = time,
                        showActions = showActions,
                        readOnly = readOnly,
                        onCopy = { clipboard.setText(AnnotatedString(t.text)) },
                        onEdit = { editingTurn = t; editText = t.text },
                        onDelete = { deletingTurn = t },
                    )
                } else {
                    CompanionBubble(
                        text = t.text,
                        name = companionName,
                        monogram = monogram,
                        time = time,
                        showActions = showActions,
                        showRegenerate = isLast,
                        readOnly = readOnly,
                        onCopy = { clipboard.setText(AnnotatedString(t.text)) },
                        onEdit = {},
                        onDelete = { deletingTurn = t },
                        onRegenerate = {
                            val id = sessionId
                            if (id != null && !busy && !exiting && !readOnly && !hardExceeded && gateOpen()) {
                                busy = true
                                error = null
                                scope.launch {
                                    runCatching { manager.regenerate(id) }
                                        .onFailure { error = humanModelError(it) }
                                    reloadTurns(id)
                                    busy = false
                                }
                            }
                        },
                    )
                }
            }
            if (busy) {
                item {
                    CompanionBubble(
                        text = "…",
                        name = companionName,
                        monogram = monogram,
                        time = null,
                        showActions = false,
                        showRegenerate = false,
                        readOnly = readOnly,
                        onCopy = {},
                        onEdit = {},
                        onDelete = {},
                        onRegenerate = {},
                    )
                }
            }
        }

        if (!readOnly) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    enabled = sessionId != null && !busy && !exiting,
                    placeholder = { Text("Message") },
                )
                Button(
                    enabled = sessionId != null && !busy && !exiting && input.isNotBlank() && !hardExceeded,
                    onClick = {
                        val id = sessionId ?: return@Button
                        if (!gateOpen() || hardExceeded) return@Button
                        val text = input.trim()
                        input = ""
                        busy = true
                        error = null
                        scope.launch {
                            runCatching { manager.turn(id, text) }
                                .onFailure { error = humanModelError(it) }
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
                        if (result.isSuccess) {
                            runCatching { manager.summarizeSession(id) }
                            exiting = false
                            onBack()
                        } else {
                            exiting = false
                        }
                    }
                },
            ) { Text(if (exiting) "Closing…" else "Exit") }
        }
    }

    editingTurn?.let { turn ->
        AlertDialog(
            onDismissRequest = { editingTurn = null },
            title = { Text("Edit message") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = editText.isNotBlank(),
                    onClick = {
                        val id = sessionId ?: return@TextButton
                        val newText = editText.trim()
                        runCatching { manager.editUserTurn(id, turn.id, newText) }
                            .onFailure { error = humanModelError(it) }
                        editingTurn = null
                        reloadTurns(id)
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingTurn = null }) { Text("Cancel") } },
        )
    }

    deletingTurn?.let { turn ->
        AlertDialog(
            onDismissRequest = { deletingTurn = null },
            title = { Text("Delete message?") },
            text = { Text("This removes the message from this chat. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    val id = sessionId
                    if (id != null) {
                        runCatching { manager.deleteTurn(id, turn.id) }
                            .onSuccess { if (!it) error = "Could not delete the message" }
                            .onFailure { error = humanModelError(it) }
                        reloadTurns(id)
                    }
                    deletingTurn = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletingTurn = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun SessionsScreen(
    runtime: PrivateRuntime,
    variantId: Long,
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
) {
    val store = remember { runtime.moduleStore() }
    val manager = remember(variantId) { runtime.manager(variantId) }
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf(emptyList<SessionRecord>()) }
    var titles by remember { mutableStateOf(emptyMap<Long, String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<SessionRecord?>(null) }
    var pendingNewChat by remember { mutableStateOf<SessionRecord?>(null) }
    var step by remember { mutableStateOf(0) }
    var adult by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        runCatching { store.sessions(variantId) }
            .onSuccess { list ->
                val sorted = list.sortedByDescending { it.startedAt }
                sessions = sorted
                titles = sorted.associate { s ->
                    val title = runCatching {
                        store.turns(variantId, s.id)
                            .firstOrNull { it.role == SessionManager.ROLE_USER }
                            ?.text
                            ?.trim()
                            ?.replace(Regex("\\s+"), " ")
                            ?.take(40)
                            ?.ifBlank { "New chat" }
                    }.getOrNull() ?: "New chat"
                    s.id to title
                }
            }
            .onFailure { error = it.message ?: "Could not read chats" }
    }

    LaunchedEffect(variantId) { refresh() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Chats", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
        Hint("Your private chats for this variant. Tap one to read it; ended chats open read-only.")
        error?.let { Hint(it) }

        Button(
            enabled = !busy,
            onClick = {
                val open = sessions.firstOrNull { it.endedAt == null }
                if (open != null) {
                    step = 0
                    adult = false
                    pendingNewChat = open
                } else {
                    busy = true
                    error = null
                    scope.launch {
                        runCatching { manager.enter() }
                            .onSuccess { newId -> onOpenSession(newId) }
                            .onFailure { error = it.message ?: "Could not start a chat" }
                        busy = false
                    }
                }
            },
            modifier = Modifier.padding(top = 4.dp),
        ) { Text("New chat") }

        SectionTitle("Chats (${sessions.size})")
        sessions.forEach { s ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { onOpenSession(s.id) }) {
                        Text(titles[s.id] ?: "New chat", style = MaterialTheme.typography.titleSmall)
                        Text(
                            formatSessionDate(s.startedAt) + if (s.endedAt == null) " · Open" else " · Ended",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { pendingDelete = s }) { Text("Delete") }
                }
            }
        }
        if (sessions.isEmpty()) Hint("No chats yet.")
    }

    pendingDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this chat?") },
            text = { Text("This removes the chat from this phone. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { store.deleteSession(variantId, s.id) }
                        .onFailure { error = it.message ?: "Could not delete the chat" }
                    pendingDelete = null
                    refresh()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }

    pendingNewChat?.let { open ->
        AlertDialog(
            onDismissRequest = { pendingNewChat = null },
            title = { Text("Start a new chat?") },
            text = {
                Column {
                    Hint("How did that chat feel? Recorded only in this app.")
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
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        val id = open.id
                        pendingNewChat = null
                        busy = true
                        error = null
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    manager.exit(id, closenessStep = step, adultEmulated = adult)
                                }
                                manager.enter()
                            }
                                .onSuccess { newId -> onOpenSession(newId) }
                                .onFailure { error = it.message ?: "Could not start a chat" }
                            busy = false
                            refresh()
                        }
                    },
                ) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { pendingNewChat = null }) { Text("Cancel") } },
        )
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