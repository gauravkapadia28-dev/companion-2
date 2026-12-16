# CHAT-04 — SessionManager session actions (greeting, regenerate, edit/delete, spend helpers, settings)

Module-only change to `module/src/main/kotlin/com/companion2/module/Session.kt` (one file, complete).
Existing helpers you can use: `store.turns(variantId, sessionId)`, `store.editTurn(variantId, turnId, text, at): Turn?`,
`store.deleteTurn(variantId, turnId): Boolean`, `store.deleteSession(variantId, sessionId): Boolean`,
`store.get/put(variantId, key)`, `ChatMessage(role, content)` ("user"/"assistant"), `contractJson` snapshot decode,
`spend.session.<id>` / `spend.session.<id>.unknown` keys, `monthlySpendUsd(now)` (private), `recordSpend(cost, now)`.

## Add to `SessionManager` (keep every existing method/behaviour; reuse existing checks)

1. Constants on the companion object (kv keys are already variant-scoped): `KEY_GREETING = "greeting"`,
   `KEY_PRIVATE_MEMORY = "privateMemory"`, `KEY_GEN_TEMPERATURE = "gen.temperature"`,
   `KEY_GEN_MAX_TOKENS = "gen.maxTokens"`.
2. Generation settings helpers:
   - `fun generationTemperature(): Double` = kv temperature parsed, coerced 0.0..1.5, else `config.temperature`.
   - `fun generationMaxTokens(): Int` = kv maxTokens parsed, coerced 100..1600, else `config.maxTokens`.
   - `fun setGenerationTemperature(value: Double?)` / `fun setGenerationMaxTokens(value: Int?)` — put coerced value or null into kv.
   - Use `generationTemperature()`/`generationMaxTokens()` instead of `config.temperature`/`config.maxTokens`
     in `turn()` and the new methods below.
3. Bounded `{{history}}`: render the `history` template value from the same rolling window used for the
   messages list (not from all prior turns), keeping the same "Name: text" line format; the existing
   system-prompt build otherwise stays as is.
4. `fun monthSpendUsd(now: Long = clock()): Double = monthlySpendUsd(now)` (public read accessor).
5. `suspend fun ensureGreeting(sessionId: Long, now: Long = clock()): Turn?`
   - Returns null (never throws) when: gate is not open (`!gate.isOpen(now)`), session missing, session ended,
     or the session already has turns.
   - Cached: kv `KEY_GREETING` non-blank -> record that text as a companion turn and return it.
   - Otherwise generate once: same system-prompt build as `turn()` (empty history), messages =
     `listOf(ChatMessage("user", GREETING_CUE))` with `GREETING_CUE = "(Open the conversation in character with a short greeting.)"`,
     maxTokens = `minOf(generationMaxTokens(), 200)`, temperature = `generationTemperature()`. Reuse the
     same spend/unknown-cost handling as `turn()` on success; on any model exception return null and write nothing.
   - On a non-blank reply: cache text in kv `KEY_GREETING`, record a companion `Turn` at `now`, return it.
6. `suspend fun regenerate(sessionId: Long, now: Long = clock()): String`
   - Same pre-checks as `turn()` (gate.requireOpen, session exists, not ended, pinned in allowlist, monthly cap,
     per-session cap, unknown-cost marker) — throw the same errors.
   - Require the session's last turn to be a companion turn with a user turn before it (else `error(...)` with a
     short message). Rebuild the system prompt + windowed conversation from the turns up to and including that
     preceding user turn, call the model (same model/tokens/temperature rules as `turn()`), handle spend /
     unknown-cost exactly like `turn()`, replace that companion turn via `store.editTurn(variantId, turnId, replyText, now)`,
     return the new text. On a model exception nothing is written except whatever already existed; the exception propagates.
7. Edits/deletes (no gate check, no model call):
   - `fun editUserTurn(sessionId: Long, turnId: Long, text: String, now: Long = clock()): Turn?` — session must exist
     and not be ended (`check(session.endedAt == null)`); only a turn of role `ROLE_USER` in that session is
     editable; delegate to `store.editTurn`; null if not found/not a user turn.
   - `fun deleteTurn(sessionId: Long, turnId: Long): Boolean` — same session/ended checks; delegate to `store.deleteTurn`.
   - `fun deleteSession(sessionId: Long): Boolean = store.deleteSession(variantId, sessionId)`.
8. `fun clearUnknownCost(sessionId: Long, now: Long = clock()): Boolean` — deletes the kv key
   `sessionUnknownKey(sessionId)` for this variant; returns true if the variant exists (no throw).

## Rules
- Output only `module/src/main/kotlin/com/companion2/module/Session.kt`, complete, in the standard `--- FILE: <path> ---` block.
- Keep comments short and in the repo's KDoc style; no Android imports; fail-closed semantics intact.
- Do not change `enter()`, `exit()`, `spendStatus()`, or any existing public method signature.
