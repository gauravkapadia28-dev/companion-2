# CHAT-06 — private memory of sessions (PromptPack optional template + SessionManager.summarizeSession)

Module-only change (pure JVM). The module keeps its own private memory of past sessions; it never leaves the app.
Everything you need already exists in the files given (read them): `PromptPack.fill`, `SessionManager` helpers
`renderPersona`, `monthlySpendUsd`, `sessionSpendUsd`, `recordSpend`, `generationTemperature()`, `generationMaxTokens()`,
`policy.pinnedModel`, keys `KEY_PRIVATE_MEMORY`, `sessionSpendKey`, `sessionUnknownKey`, `contractJson`.

## Files (output both, complete)

1. `module/src/main/kotlin/com/companion2/module/PromptPack.kt`
   - Add `val memorySummary: String?` (lazy) that returns `read("memory_summary.txt")` — null when absent, never throws.
   - Keep `sessionSystem` and `fill` exactly as they are.
2. `module/src/main/kotlin/com/companion2/module/Session.kt`
   - Constants on the companion object: `SUMMARY_CUE = "(Write the memory note now.)"`, `MAX_PRIVATE_MEMORY_ENTRIES = 8`.
   - Private helpers:
     * `private fun privateMemory(): List<String>` — decode kv `KEY_PRIVATE_MEMORY` (JSON array of strings via
       kotlinx.serialization `ListSerializer(String.serializer())` with `contractJson`), `runCatching` -> emptyList on any error.
     * `private fun renderMemories(snapshot: SessionSnapshot): String` — the current snapshot memories block
       (`snapshot.memories.joinToString("\n") { "- ${it.text}" }`); if `privateMemory()` is non-empty append a blank line
       then `"From your private conversations:"` and one `"- <entry>"` line per entry. Use this for the `"memories"`
       template value in `turn()`, `regenerate()` and `ensureGreeting()` (replace the inline joinToString there).
   - Add `suspend fun summarizeSession(sessionId: Long, now: Long = clock()): String?`:
     * Fail-soft: return null (never throw, write nothing) when any precondition fails:
       `!gate.isOpen(now)`; `prompts.memorySummary == null`; session missing; `policy.pinnedModel !in policy.allowlist`;
       `monthlySpendUsd(now) >= policy.monthlyBudgetCapUsd`; `sessionSpendUsd(sessionId) >= policy.perSessionCostCapUsd`;
       `store.get(variantId, sessionUnknownKey(sessionId)) != null`; or the session has no turns.
     * Works for an ended session (that is the normal call site, right after `exit()`).
     * Build: decode the session snapshot; `transcript` = the session's turns as `"<Name>: <text>"` lines using the same
       naming rule as the turn history (persona.userName / persona.name, fallback "You"/"Them"); `system` =
       `PromptPack.fill(prompts.memorySummary, mapOf("persona" to renderPersona(snapshot), "transcript" to transcript))`;
       `messages = listOf(ChatMessage("user", SUMMARY_CUE))`; `model = policy.pinnedModel`;
       `maxTokens = minOf(generationMaxTokens(), 200)`; `temperature = generationTemperature()`.
     * Call `model.complete` inside runCatching; on exception return null and write nothing.
     * Cost handling exactly like `turn()`: if `reply.costUsd < 0.0` store the unknown marker
       (`store.put(variantId, sessionUnknownKey(sessionId), "1")`) and return null; else
       record `sessionSpendKey(sessionId)` + `recordSpend(reply.costUsd, now)`.
     * If `reply.text.isBlank()` return null (spend already recorded as above).
     * Append the trimmed reply text to `privateMemory()`, keep at most `MAX_PRIVATE_MEMORY_ENTRIES` (drop oldest first),
       encode with `contractJson.encodeToString(ListSerializer(String.serializer()), entries)` into kv `KEY_PRIVATE_MEMORY`,
       return the summary text.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Keep every existing method, signature and behaviour; no Android imports; no logging of turn/prompt text.
- Tests are NOT part of this step.
