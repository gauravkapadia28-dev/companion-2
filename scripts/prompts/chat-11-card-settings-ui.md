# CHAT-11 — character card, spend surfacing, error mapping, clear unknown cost

App-only change to `demo-app/app/src/main/java/com/companion2/app/ui/Screens.kt` and
`demo-app/app/src/main/java/com/companion2/app/ui/Companion2Root.kt` (both complete).
Available: `runtime.intake().stored()?.snapshot` (`SessionSnapshot(persona{name,userName,relationship,stage,personality,values,interests,voiceNotes}, relationship{warmth,trust,stage,notes}, memories List<MemoryLine(text, kind, importance, createdAt)>, recentTranscript, takenAt)`);
`manager.spendStatus(sessionId, now): SpendStatus(sessionSessionSpendUsd, monthSpendUsd, sessionLevel, monthLevel)` and
`SpendLevel.OK / SOFT_EXCEEDED / HARD_EXCEEDED` (com.companion2.module);
`manager.clearUnknownCost(sessionId): Boolean`; `SessionManager.sessionUnknownKey(sessionId): String`;
`ModelException` (com.companion2.module) with `reason: String?` and `status: Int`.

## 1. `Screens.kt`

- New read-only composable `CharacterCardScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit)`:
  * Header row: "Character" + Back OutlinedButton.
  * If `runtime.intake().stored()?.snapshot == null`: Hint "No companion shared yet." and return.
  * Otherwise show: a circular monogram (first letter of persona.name) and the persona name as headline;
    `"<relationship> · <stage>"`; optional labelled lines for personality, values, interests, voiceNotes (skip blanks);
    a small relationship line (`"warmth <warmth> · trust <trust> · <stage>"` plus notes when non-blank);
    "Memories" section listing `memories` as `"- <text>  (<kind>)"`; a count line for recentTranscript.
    Plain, dignified, read-only; use existing Hint/SectionTitle/Card style.
- `ChatScreen` — extend signature (defaults keep existing callers compiling):
  `fun ChatScreen(runtime: PrivateRuntime, variantId: Long, onBack: () -> Unit, initialSessionId: Long? = null, onOpenSessions: (() -> Unit)? = null, onOpenCard: (() -> Unit)? = null)`
  * Header: add OutlinedButton "Card" (disabled while exiting) when `onOpenCard != null`.
  * Spend surfacing (normal mode): whenever session turns reload, compute
    `runCatching { manager.spendStatus(id, runtime.now()) }.getOrNull()` into local state; show a Hint
    "Nearing the spend limit." when either level is SOFT_EXCEEDED; when either level is HARD_EXCEEDED show
    "Spend cap reached — sending is disabled." and disable Send, Regenerate and Exit-disabled? (keep Exit enabled)
    — send + regenerate must be disabled at hard cap.
  * Human errors: add `private fun humanModelError(e: Throwable): String` mapping `ModelException.reason`:
    "unauthorized" -> "OpenRouter rejected the key", "rate_limited" -> "Rate limited — try again shortly",
    "server_error" or status >= 500 -> "OpenRouter error — try again", "no_message_content" -> "Empty reply from the model";
    anything else -> `e.message` trimmed to 120 chars or "Something went wrong". Use it for the send/regenerate/edit/delete
    error hints instead of raw `it.message`.
  * Unknown-cost action: if `store.get(variantId, SessionManager.sessionUnknownKey(id)) != null` show a Hint
    "Spend for this chat is unaccounted — further turns are refused." and a TextButton "Clear unaccounted cost"
    calling `runCatching { manager.clearUnknownCost(id) }` then reloading turns (and re-checking the marker).

## 2. `Companion2Root.kt`

- Add route `"card/{variantId}"` -> `CharacterCardScreen(runtime, id, onBack = { nav.popBackStack() })`.
- In the chat route pass `onOpenCard = { nav.navigate("card/$variantId") }` alongside the existing params.
- Keep every other route unchanged.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Compose Material3; keep compiling; never log prompt/turn content; short user-facing text.
