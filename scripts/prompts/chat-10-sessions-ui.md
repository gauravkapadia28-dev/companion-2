# CHAT-10 — sessions list, read-only transcript, New chat (app UI)

App-only change to `demo-app/app/src/main/java/com/companion2/app/ui/Screens.kt` and
`demo-app/app/src/main/java/com/companion2/app/ui/Companion2Root.kt` (both complete).
Available now: `store.sessions(variantId): List<SessionRecord>`, `store.session(variantId, id)`,
`store.turns(variantId, sessionId)`, `store.deleteSession(variantId, sessionId): Boolean`,
`manager.enter(): Long`, `manager.exit(sessionId, closenessStep = 0, stop = false, adultEmulated = false)`,
`SessionManager.ROLE_USER`, `Turn`, `SessionRecord(id, variantId, startedAt, endedAt?, snapshotJson)`.

## 1. `Screens.kt`

- `ChatScreen` — extend signature (existing callers keep compiling via defaults):
  `fun ChatScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit, initialSessionId: Long? = null, onOpenSessions: (() -> Unit)? = null)`
  * Header row: when `onOpenSessions != null` add an OutlinedButton "Chats" (disabled while `exiting`) calling it; keep Back.
  * When `initialSessionId != null`: do NOT call `enter()`/`ensureGreeting()`; use that session id; load its
    turns (still respects the gate `locked` guard); set `readOnly = true` when `store.session(variantId, id)?.endedAt != null`.
  * In read-only mode: hide the input row, the close-session section and Edit/Delete/Regenerate actions
    (Copy may stay), show a Hint "Read-only chat." and skip the greeting call; everything else unchanged.
- New composable `SessionsScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit, onOpenSession: (Long) -> Unit)`:
  * List `store.sessions(variantId)` newest first (`sortedByDescending { it.startedAt }`).
  * Title: first turn with role `SessionManager.ROLE_USER` → text trimmed, newlines collapsed, `take(40)`,
    fallback `"New chat"`; date from `startedAt` via `java.text.SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())`;
    append `" · Open"` when `endedAt == null` else `" · Ended"`.
  * Tapping a row calls `onOpenSession(session.id)`. Each row has a Delete TextButton with a confirmation
    AlertDialog ("Delete this chat?" / confirm -> `runCatching { store.deleteSession(variantId, id) }`, refresh list).
  * "New chat" button: find the latest open session (`endedAt == null`). If one exists show a dialog with the
    existing exit rating controls (FilterChips Colder(-1)/Same(0)/Warmer(1) + Checkbox "Adult content happened")
    and Confirm/Cancel; on Confirm call `manager.exit(open.id, closenessStep = step, adultEmulated = adult)` then
    `manager.enter()` and pass the new id to `onOpenSession`. If none is open just call `manager.enter()` and
    `onOpenSession(newId)`. Wrap in runCatching; show a short error hint on failure.
  * Header row: title "Chats" + Back OutlinedButton. Use the file's existing Hint/SectionTitle/Card style.
- `VariantsScreen` — add parameter `onOpenSessions: (Long) -> Unit` after `onOpenVariant`; each variant row gets
  an extra TextButton "Chats" calling `onOpenSessions(v.variantId)`.

## 2. `Companion2Root.kt`

- Chat route becomes `"chat/{variantId}?sessionId={sessionId}"` with
  `navArgument("sessionId") { type = NavType.LongType; defaultValue = -1L }` (import `androidx.navigation.NavType`
  and `androidx.navigation.navArgument`); pass `initialSessionId = sessionId.takeIf { it >= 0 }` and
  `onOpenSessions = { nav.navigate("sessions/$variantId") }` to ChatScreen.
- Add route `"sessions/{variantId}"` rendering `SessionsScreen(runtime, id, onBack = { nav.popBackStack() }, onOpenSession = { sid -> nav.navigate("chat/$variantId?sessionId=$sid") })`.
- `VariantsScreen` call gains `onOpenSessions = { id -> nav.navigate("sessions/$id") }`.
- Keep home, gate, settings routes unchanged.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Compose Material3; keep it compiling; no content logging; short error text via runCatching.
