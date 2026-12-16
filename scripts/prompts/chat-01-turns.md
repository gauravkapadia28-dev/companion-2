# CHAT-01 — role-tagged messages + rolling context window + no orphaned user turn

Module-only change (pure JVM, package com.companion2.module). Today `ModelClient.complete` takes
`messages: List<String>` and `OpenRouterClient` sends each string as role `user`; `SessionManager.turn`
records the user turn BEFORE calling the model and only sends the newest user text (history is only
flattened into the `{{history}}` template var).

## Files (output both, complete)

1. `module/src/main/kotlin/com/companion2/module/ModelClient.kt`
   - Add `data class ChatMessage(val role: String, val content: String)` (role is "user" or "assistant").
   - Change `ModelClient.complete` to take `messages: List<ChatMessage>` (same other params:
     model, system, messages, maxTokens, temperature).
   - `OpenRouterClient.complete`: build the JSON `messages` array as the system message
     `{role:"system", content:system}` followed by each ChatMessage using its own role/content.
     Everything else (headers, error classification, usage/cost parsing, ModelReply) unchanged.
2. `module/src/main/kotlin/com/companion2/module/Session.kt`
   - Add named constants: `MAX_CONTEXT_TURNS = 24`, `MAX_CONTEXT_CHARS = 6000`.
   - In `turn(sessionId, userText, now)`:
     * Keep ALL existing checks and their order BEFORE the model call: gate.requireOpen, session
       lookup, ended check, pinned-model-in-allowlist, monthly cap, per-session spend cap,
       unknown-cost marker check.
     * Build the conversation: `prior = store.turns(variantId, sessionId)`; take a rolling window of
       the most recent prior turns — iterate from newest to oldest, keep a turn while count <
       MAX_CONTEXT_TURNS and accumulated chars (role + text) <= MAX_CONTEXT_CHARS; always keep the
       newest turn; restore oldest-first order. Map window: role "user" -> "user", role "companion"
       -> "assistant"; append `ChatMessage("user", userText)`.
     * Keep the system prompt build exactly as today (same PromptPack.fill values incl. {{history}}).
     * Call `model.complete(model = policy.pinnedModel, system = system, messages = conversation,
       maxTokens = config.maxTokens, temperature = config.temperature)`.
     * Record the turns only AFTER a successful reply: first the user turn then the companion turn
       (same Turn fields as today). On a model exception nothing is written (no user turn, no spend,
       no month slice) and the exception propagates.
     * Spend recording / unknown-cost marker logic unchanged (still only on success).
   - Update the KDoc above turn() to describe the new ordering and windowing (short, house style).

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Do NOT change any other behaviour: exit(), spend helpers, captureDebugBodies, ModelException.
- Tests are NOT part of this step (the next step updates ModelClientTest.kt and SessionTest.kt).
