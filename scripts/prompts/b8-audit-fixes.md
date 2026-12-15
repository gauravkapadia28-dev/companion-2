# B8 — fix the four consultant MUST-FIX findings (pre-audit)

A consultant review flagged four defects. Fix them EXACTLY as specified, changing
only what the fixes require. Output the complete fixed files listed at the end.
Cite nothing else, add no features, keep all privacy comments.

## Fix 1 — PrivateRuntime: ONE authoritative store instance (stale-cache bug)

Today `moduleStore()` and `gate()` build a NEW PrivateModuleStore/PrivateGateStorage
(and thus a fresh in-memory index) on every call. Two instances over the same files
can resurrect deleted variants and reuse ids. Fix: create ONE PrivateModuleStore and
ONE PrivateGateStorage lazily (double-checked @Volatile or @Synchronized singleton
fields) and return those same instances for the process lifetime. Every caller
(including screens) must get the same instance.

## Fix 2 — PrivateRuntime + BridgeCompanionPort: no stale enable toggle

SessionManager is cached per variant and captures a port/bridge built with
`writeDigests = app.settings().intimacyModule` AT CONSTRUCTION. If the owner toggles
the module off, cached managers keep the old value. Fix: change `BridgeCompanionPort`
to take a `bridgeProvider: () -> IntimacyBridge` and call it inside BOTH methods
(snapshot/applyDigest), so every use reads a fresh IntimacyBridge with the current
setting. PrivateRuntime.manager() then passes `{ bridge() }`. Update
BridgeCompanionPortTest accordingly (provider invoked per call; a provider that
returns a bridge with writeDigests=false must cause applyDigest to return false).

## Fix 3 — PrivateRuntime: consent lifecycle fails closed

The per-crossing approval has three holes: (a) a second request overwrites the
first live one; (b) `runBlocking { await() }` can wait forever; (c) `approve()`
completes even stale requests. Fix in PrivateRuntime:
- `requestApproval`: if `approvalRequest.value != null`, return false immediately
  (one live request; a second crossing during a pending one is DENIED, not queued).
- Publish the request, then `runBlocking { withTimeout(REQUEST_TIMEOUT_MS) { responder.await() } }`
  with REQUEST_TIMEOUT_MS = 300_000; on timeout return false and clear the live
  request if it is still the same one.
- `approve(request, allowed)`: complete ONLY if `approvalRequest.value === request`;
  always clear the live slot when it matches. A stale request is never completed
  as approved; complete its deferred with false so no waiter leaks.

## Fix 4 — PrivateScreens: gate recheck on the chat screen

PrivateChatScreen resumes an open session and shows turns without checking the
gate. Fix: at composition (and via a LifecycleResumeEffect or on every
reloadTurns/send), check `runtime.gate().isOpen(now)`; when closed, render a locked
state (short message + Lock button that calls `runtime.gate().lock()` … no: when
CLOSED show the message "The private module is locked." and a Back button; do not
load turns, do not allow send). All module calls in the screen stay wrapped in
runCatching. Note the module's own turn() also fails closed — the UI check is
defense in depth, keep both.

## Files to output (complete, in --- FILE: shape)

1. app/src/main/java/com/companionapp/privatechat/BridgeCompanionPort.kt
2. app/src/main/java/com/companionapp/privatechat/BridgeCompanionPortTest.kt
3. app/src/main/java/com/companionapp/privatechat/PrivateRuntime.kt
4. app/src/main/java/com/companionapp/privatechat/PrivateScreens.kt

Attached below: the current contents of these four files (some already carry the
final signatures; the test file's six-vector assertions must keep passing). The
consultant's full findings are quoted in this prompt above — they are the spec.
