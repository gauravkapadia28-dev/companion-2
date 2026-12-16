# CHAT-07 — new module test file PrivateMemoryTest for summarizeSession + private memory rendering

Add ONE new test file (complete): `module/src/test/kotlin/com/companion2/module/PrivateMemoryTest.kt`
(package com.companion2.module; kotlin.test + kotlinx.coroutines.test.runTest). Read Session.kt/PromptPack.kt for
exact names (`KEY_PRIVATE_MEMORY`, `SUMMARY_CUE`, `MAX_PRIVATE_MEMORY_ENTRIES`, `memorySummary`, `summarizeSession`).

## Setup pattern

`InMemoryModuleStore()`, `var nowMs`, `AdultGate(store.gateStorage) { nowMs }`, one variant created at 0, a
`CompanionPort` stub returning `SessionSnapshot(persona = PersonaSnapshot(name = "Sam", userName = "G"), memories = listOf(MemoryLine("lives in Lyon", "fact", 3, 1)), takenAt = now)`,
a local `ModelClient` stub recording `calls`, `lastSystem`, `lastMessages: List<ChatMessage>?`, `lastMaxTokens`,
with `var nextReply`, `var costUsd = 0.001`, `var failNext = false` (throws `ModelException("down", 500, "server_error")`),
and a `PromptPack` whose reader returns `"persona {{persona}} | memories {{memories}} | history {{history}} | transcript {{transcript}}"`
for `"session_system.txt"` and `"persona {{persona}} | transcript {{transcript}}"` for `"memory_summary.txt"`
(tests that need the template missing use a PromptPack that returns null for `"memory_summary.txt"`).
Confirm the gate (`gate.confirmAdult(at = nowMs)`) before opening sessions.

## Tests (exact names required)

1. `summarizeWithoutTemplateReturnsNull` — PromptPack reader without memory_summary.txt: `summarizeSession(id)` returns
   null and model.calls == 0.
2. `summarizeGateClosedReturnsNull` — do not confirm the gate (build a second gate/manager or lock the gate after
   `enter` + `turn`): returns null, no model call.
3. `summarizeAppendsMemoryAndRecordsSpend` — enter, `turn(id, "hi")`, `exit(id)`, `nextReply = "They talked about the move."`;
   `summarizeSession(id)` returns that text; `store.get(variant.variantId, SessionManager.KEY_PRIVATE_MEMORY)` contains the
   text; `spendUsd() > 0`; the system prompt the model saw contains `"G: hi"` (transcript) and `"Sam"`; `lastMaxTokens <= 200`.
4. `summarizeSessionWithoutTurnsReturnsNull` — enter a session with no turns and call `summarizeSession(id)` -> null, no model call.
5. `summarizeModelFailureIsFailSoft` — `failNext = true`; returns null, no memory stored, no exception.
6. `summarizeUnknownCostMarksAndReturnsNull` — `costUsd = -1.0`; returns null, memory stays empty/null, and
   `store.get(variant.variantId, SessionManager.sessionUnknownKey(id)) != null`.
7. `summarizeBlankReplyStoresNoMemory` — `nextReply = "   "`; returns null and `KEY_PRIVATE_MEMORY` is null or empty.
8. `privateMemoryCapsAtEightEntries` — call `summarizeSession` 9 times (each time set a distinct `nextReply`, e.g.
   "summary i", and `sessionUnknownKey` must not block: sessions are separate—simplest is to create 9 separate
   sessions or clear the unknown marker is not needed since cost is 0.001) -> the stored JSON list has exactly
   `SessionManager.MAX_PRIVATE_MEMORY_ENTRIES` (8) entries and does NOT contain "summary 1" (oldest dropped) but does contain "summary 9".
9. `privateMemoryRenderedInNextTurnsMemories` — after a successful `summarizeSession`, open a new session, `turn(id2, "hi")`;
   the system prompt the model saw contains `"From your private conversations:"` and the summary text (and still
   contains the snapshot memory `"lives in Lyon"` and the old `"{{memories}}"` heading text).

## Rules
- Output only that one file, complete, in the standard `--- FILE: <path> ---` block.
- Do not modify production code or existing tests.
