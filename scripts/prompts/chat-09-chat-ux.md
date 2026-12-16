# CHAT-09 — ChatScreen UX refresh (bubbles, timestamps, auto-scroll, typing, message actions, regenerate)

App-only change to `demo-app/app/src/main/java/com/companion2/app/ui/Screens.kt` (one file, complete).
Keep every existing screen and helper in the file; only `ChatScreen` (and small private helpers you add) changes.
`ChatScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit)` keeps its exact signature and the
lock/variant-missing guards, input row, close-session section (Colder/Same/Warmer chips + adult checkbox + Exit) and Back button.

## Manager calls available (com.companion2.module.SessionManager, from `runtime.manager(variantId)`)
- `suspend ensureGreeting(sessionId: Long): Turn?` — returns the opening companion turn (generated/cached); fail-soft null.
- `suspend regenerate(sessionId: Long): String` — replaces the last companion turn; throws on failure.
- `fun editUserTurn(sessionId: Long, turnId: Long, text: String): Turn?` — edits a user turn; throws on ended session.
- `fun deleteTurn(sessionId: Long, turnId: Long): Boolean` — deletes a turn.
- `suspend summarizeSession(sessionId: Long): String?` — fail-soft private memory summary (call after exit).
- `Turn(id, variantId, sessionId, role ("user"|"companion"), text, at)`; `SessionManager.ROLE_USER`.

## Required changes in ChatScreen

1. Greeting: after opening/resuming the session inside the existing `LaunchedEffect(variantId)` (after
   `sessionId = id; reloadTurns(id)`), if the session has no turns call `runCatching { manager.ensureGreeting(id) }`
   and reload turns when non-null. Must not block or crash on null/exception.
2. Message list: replace the `verticalScroll` turns Column with a `LazyColumn` (`rememberLazyListState`),
   auto-scrolling to the newest item whenever `turns.size` (or busy) changes via `LaunchedEffect`.
3. Bubbles: user turns right-aligned in a tinted surface bubble; companion turns left-aligned with a small
   circular monogram (first letter of `companionName`) and the companion name; each bubble shows a small
   timestamp `HH:mm` from `Turn.at` (use `java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())`).
4. Typing indicator: while `busy`, show an extra left-aligned companion bubble containing "…".
5. Per-message actions (small text-button row under each bubble, only when `sessionId != null && !exiting && !busy`):
   - Copy (all turns): `LocalClipboardManager.current.setText(AnnotatedString(turn.text))`.
   - Edit (user turns only): AlertDialog with an OutlinedTextField prefilled with the turn text; Save calls
     `manager.editUserTurn(id, turn.id, editedText)` inside runCatching (show the error on failure), then reload turns.
   - Delete (all turns): confirmation AlertDialog; confirm calls `manager.deleteTurn(id, turn.id)`, then reload turns.
   - Regenerate: shown only under the LAST companion turn (the last item when its role is companion); busy-guarded,
     calls `manager.regenerate(id)`, reloads turns, shows the error text on failure.
6. Per-action failures go into the existing `error` hint (short message), never crash.
7. Exit: after a successful `manager.exit(...)`, call `runCatching { manager.summarizeSession(id) }` (ignore the
   result; fail-soft) before `onBack()`, still inside the same coroutine with `exiting` guard; keep the Exit button
   disabled while `exiting`.

## Rules
- Output only `demo-app/app/src/main/java/com/companion2/app/ui/Screens.kt`, complete, in the standard `--- FILE: <path> ---` block.
- Compose Material3 only; keep existing imports style; do not change Companion2Root.kt or any other screen's behaviour.
- No content logging; wrap risky calls in runCatching; short errors.
