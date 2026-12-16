# CHAT-02b — update ModelPolicyTest and ModelClientTest for ChatMessage

`ModelClient.complete` now takes `messages: List<ChatMessage>` (`data class ChatMessage(val role: String,
val content: String)`, roles "user"/"assistant"); `OpenRouterClient` sends the system message then each
ChatMessage with its own role. `ModelPolicy.DEFAULT.pinnedModel` is now `"deepseek/deepseek-chat"`.

## Files (output both, complete)

1. `module/src/test/kotlin/com/companion2/module/ModelPolicyTest.kt`
   - Update the private `FakeModel : ModelClient` and the anonymous `object : ModelClient` in
     `unknownCostFailsClosedAndRecordsNothing` to `messages: List<ChatMessage>`.
   - Leave every other test unchanged (the pinned-model guard test already exists).
2. `module/src/test/kotlin/com/companion2/module/ModelClientTest.kt`
   - Update every `client.complete(... messages ...)` call site from `listOf("hi")` to
     `listOf(ChatMessage("user", "hi"))` (and any other list-of-strings call sites); replace stale
     `"deepseek-flash"` / `"m"` model strings with `"deepseek/deepseek-chat"` where they are test model ids.
   - Extend the first request-body test (or add `requestMapsRolesInOrder`) asserting the decoded request
     JSON `messages` array is: index 0 has role "system" and the system text; then the ChatMessage list in
     order, each with its own role and content. For example call
     `complete("deepseek/deepseek-chat", "sys", listOf(ChatMessage("user","u1"), ChatMessage("assistant","a1"), ChatMessage("user","u2")), 100, 0.5)`
     and assert roles == ["system","user","assistant","user"] and contents == ["sys","u1","a1","u2"].
   - Keep all other tests (usage/cost/error hygiene) intact.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Do not modify production code.
