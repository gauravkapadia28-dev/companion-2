# CHAT-05 — new module test file ChatActionsTest for the CHAT-04 session actions

Add ONE new test file (complete): `module/src/test/kotlin/com/companion2/module/ChatActionsTest.kt`
(package com.companion2.module; kotlin.test + kotlinx.coroutines.test.runTest like SessionTest.kt).

## Setup pattern (use inside the test class)

Use `InMemoryModuleStore()`, `var nowMs`, `AdultGate(store.gateStorage) { nowMs }`, `store.createVariant(label = null, at = 0)`,
a `CompanionPort` stub returning a `SessionSnapshot(persona = PersonaSnapshot(name = "Sam", userName = "G"), takenAt = now)`,
a local `ModelClient` stub that records `calls`, `lastMessages: List<ChatMessage>?`, `lastMaxTokens`, `lastTemperature`,
has `var nextReply = "generated reply"`, `var costUsd = 0.001`, `var failNext = false` (throws
`ModelException("model down", status = 500, reason = "server_error")`), and a `PromptPack` returning
`"persona {{persona}} | relationship {{relationship}} | memories {{memories}} | transcript {{transcript}} | history {{history}}"`
for `"session_system.txt"`. Confirm the gate with `gate.confirmAdult(at = nowMs)` before opening sessions.

## Tests (exact names required)

1. `greetingIsGeneratedOnceAndCached` — enter session with zero turns; `ensureGreeting(id)` returns a companion
   Turn with the model text, records it (`store.turns(...)` has 1 companion turn), caches text in kv
   (`store.get(variantId, SessionManager.KEY_GREETING) == nextReply`), spend was recorded (`spendUsd() > 0`).
   Delete the turn via `store.deleteTurn` then call `ensureGreeting(id)` again: no new model call (calls unchanged),
   greeting comes from cache.
2. `greetingGateClosedReturnsNullWithoutModelCall` — gate not confirmed: `ensureGreeting(id)` returns null and
   model.calls == 0. Also: `ensureGreeting` on a session that already has turns returns null with no model call.
3. `greetingModelFailureIsFailSoft` — `failNext = true` before `ensureGreeting`: returns null, no turn stored,
   model exception does not escape, spend stays 0.
4. `regenerateReplacesLastCompanionTurn` — enter, `turn(id, "hi")` (model reply "r1"), change `nextReply = "r2"`,
   `regenerate(id)` returns "r2"; the session still has exactly 2 turns, the last companion turn text is "r2",
   and `model.lastMessages` for regenerate ends with the user message "hi" and carries no old companion turn after it.
5. `regenerateRequiresGateAndPrecedingUserTurn` — (a) gate.lock() then `regenerate` throws IllegalStateException;
   (b) enter + `ensureGreeting` only (greeting is a companion turn with no preceding user turn) then `regenerate` throws.
6. `regenerateModelFailureKeepsOldTurn` — `turn(id, "hi")` then `failNext = true`; `regenerate` throws;
   last companion turn text is unchanged and turn count is still 2.
7. `editUserTurnEditsOwnTurnOnly` — enter, `turn(id, "hi")`; find the user turn via `store.turns`; `editUserTurn(id, userTurn.id, "edited")`
   returns an updated Turn with text "edited"; editing the companion turn id returns null and leaves it unchanged.
8. `editAndDeleteRejectEndedSession` — enter, `exit(id)`; both `editUserTurn` and `deleteTurn` throw IllegalStateException.
   Also (on a fresh open session) `deleteTurn(id, userTurn.id)` returns true and the turn list shrinks by one.
9. `deleteSessionDelegates` — enter, `turn(id, "hi")`; `deleteSession(id)` returns true; `store.session(variant.variantId, id)` is null,
   its turns are gone, `store.get(...)` for `sessionSpendKey(id)`/`sessionUnknownKey(id)` is null; other session ids are unaffected.
10. `clearUnknownCostClearsMarker` — put "1" into `store.put(variantId, SessionManager.sessionUnknownKey(id), "1")`;
    `clearUnknownCost(id)` returns true and the key becomes null.
11. `generationSettingsDefaultAndClamp` — defaults: `generationTemperature() == 0.9`, `generationMaxTokens() == 800`
    (ModuleConfig defaults). `setGenerationTemperature(9.0)` stores 1.5 and getter returns 1.5; `setGenerationTemperature(-1.0)`
    -> 0.0; `setGenerationMaxTokens(5)` -> 100; `setGenerationMaxTokens(99999)` -> 1600; `setGenerationTemperature(null)`
    restores the default getter value.
12. `generationSettingsAreUsedByTurn` — set temperature 0.3 and maxTokens 150; `turn(id, "hi")`; the model stub saw
    lastTemperature == 0.3 and lastMaxTokens == 150.

## Rules
- Output only that one file, complete, in the standard `--- FILE: <path> ---` block.
- Do not modify production code or existing tests.
