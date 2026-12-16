# CHAT-03 — ModuleStore turn/session operations (module + app mirror)

Add three operations to `ModuleStore` and implement them in BOTH `InMemoryModuleStore` (module) and
`PrivateModuleStore` (app, `demo-app/.../privatechat/PrivateStorage.kt`, encrypted DTOs), so the app keeps
compiling and turn edit/delete/session delete work in the real app.

## Files (output both, complete)

1. `module/src/main/kotlin/com/companion2/module/ModuleStore.kt`
   - `interface ModuleStore` — add:
     ```kotlin
     fun editTurn(variantId: Long, turnId: Long, text: String, at: Long): Turn?
     fun deleteTurn(variantId: Long, turnId: Long): Boolean
     fun deleteSession(variantId: Long, sessionId: Long): Boolean
     ```
     (place them in the existing Turns / Sessions sections; short KDoc each: variant-scoped, existence-guarded)
   - `InMemoryModuleStore` — implement all three:
     * All three: if the variant does not exist return null/false and write nothing (never recreate a
       deleted variant).
     * `editTurn`: find the turn with `id == turnId` in that variant; replace it with
       `copy(text = text, at = at)`; return the updated Turn; null if no such turn.
     * `deleteTurn`: remove the turn with `id == turnId` from that variant; return true if removed, else false.
     * `deleteSession`: if the session id is not in that variant's sessions return false; remove the
       session record; remove every turn of that session; remove the two session-scoped kv keys
       `SessionManager.sessionSpendKey(sessionId)` and `SessionManager.sessionUnknownKey(sessionId)`;
       return true. Leave `outcomes` untouched (outcomes are variant-scoped, not linked to a session).
       Other sessions, turns, kv keys and outcomes stay byte-identical.
2. `demo-app/app/src/main/java/com/companion2/app/privatechat/PrivateStorage.kt`
   - `PrivateModuleStore` — implement the same three methods over the encrypted `VariantData` DTO lists:
     * guard with the existing `exists(variantId)`; return null/false when the variant is missing.
     * `editTurn(variantId, turnId, text, at)`: update the matching `TurnDto` (`text`, `at`), save the
       variant file, return the updated `Turn`; null if not found.
     * `deleteTurn(variantId, turnId)`: remove the matching `TurnDto`, save, return true/false.
     * `deleteSession(variantId, sessionId)`: remove the `SessionDto` and all its `TurnDto`s
       (`sessionId == sessionId`), remove kv entries `spend.session.<sessionId>` and
       `spend.session.<sessionId>.unknown`, save, return true; false if the session is missing.
       Keep other data intact; do not touch outcomes.
   - Do not change the DTO shapes, the existing methods, or `PrivateEntryStore` / `PrivateGateStorage`.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Keep the existing code style and `@Synchronized` annotations.
- Do not modify any other file (tests come in a later step).
