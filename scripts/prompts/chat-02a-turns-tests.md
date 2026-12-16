# CHAT-02a — update SessionTest and VariantScopingTest for ChatMessage + new turn tests

`ModelClient.complete` now takes `messages: List<ChatMessage>` (`data class ChatMessage(val role: String,
val content: String)`, roles "user"/"assistant"). `SessionManager.turn` now:
- builds role-tagged messages from a rolling window of prior turns (`SessionManager.MAX_CONTEXT_TURNS = 24`,
  `SessionManager.MAX_CONTEXT_CHARS = 6000`; newest turn always kept; oldest dropped first; user→"user",
  companion→"assistant") plus the current user text;
- records the user turn and companion turn ONLY after a successful model reply — a model exception writes nothing.

## Files (output both, complete)

1. `module/src/test/kotlin/com/companion2/module/SessionTest.kt`
   - Update `FakeModel` (top-level class in this file) to implement
     `suspend fun complete(model: String, system: String, messages: List<ChatMessage>, maxTokens: Int, temperature: Double): ModelReply`;
     keep `calls`, `lastSystem`, `reply`; add `var lastMessages: List<ChatMessage>? = null` (set each call) and
     `var failNext: Boolean = false` — when true throw `ModelException("model down", status = 500, reason = "server_error")` and reset it.
   - Fix any other compile breaks from the signature change only; keep all existing tests.
   - Add these tests (names must match):
     * `turnSendsPriorTurnsAsRoleTaggedMessages`: after turn("hi") then turn("hello again"), the second call's
       `lastMessages` is `[ChatMessage("user","hi"), ChatMessage("assistant","there you are"), ChatMessage("user","hello again")]`,
       and the system prompt still contains persona + memory + the "G: hi" history line.
     * `turnContextWindowDropsOldestTurns`: enter; seed 30 prior turns directly via `store.addTurn` (alternating
       user/companion, each text 300 chars); call `turn(id, "now")`; assert: the first message is NOT the oldest
       seeded turn, a late seeded turn is present, the current user text is the LAST element, and the number of
       prior turns in the window is <= `SessionManager.MAX_CONTEXT_TURNS`.
     * `modelFailureWritesNothing`: `failNext = true`; `turn` throws; assert `store.turns(variant.variantId, id)`
       is still empty, and `store.get` for `SessionManager.KEY_SPEND`, `SessionManager.sessionSpendKey(id)` and
       `SessionManager.sessionUnknownKey(id)` are null; then a next successful turn works and records 2 turns.
2. `module/src/test/kotlin/com/companion2/module/VariantScopingTest.kt`
   - Update its private `RecordingModel : ModelClient` to `messages: List<ChatMessage>` and
     `lastMessages: List<ChatMessage>?`.
   - Update the two assertions in `concurrentVariantsDoNotShareBuffers` to compare against
     `listOf(ChatMessage("user", "alpha-message"))` / `listOf(ChatMessage("user", "beta-message"))`.
   - Do not change other tests.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Do not modify production code.
