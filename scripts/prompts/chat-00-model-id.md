# CHAT-00 — fix the pinned OpenRouter model id

`ModelPolicy.DEFAULT` pins `pinnedModel = "deepseek-flash"` / `allowlist = setOf("deepseek-flash")`,
which is not a valid OpenRouter model id (real ids look like `deepseek/deepseek-chat`), so every
model call would fail. Change the pinned model to a real OpenRouter chat model id and add a guard test.

## Files (output both, complete)

1. `module/src/main/kotlin/com/companion2/module/ModelPolicy.kt`
   - In `ModelPolicy.DEFAULT`: `pinnedModel = "deepseek/deepseek-chat"` and
     `allowlist = setOf("deepseek/deepseek-chat")`. Change nothing else in this file.
2. `module/src/test/kotlin/com/companion2/module/ModelPolicyTest.kt`
   - Update any test that mentions `"deepseek-flash"` to the new id (rename test values too).
   - Add one test `pinnedModelIsAnOpenRouterId`: assert `ModelPolicy.DEFAULT.pinnedModel` matches
     the regex `^[a-z0-9._-]+/[a-z0-9._-]+$`, contains exactly one `/`, and is in
     `ModelPolicy.DEFAULT.allowlist`.

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Do not change any other behaviour in ModelPolicy (caps, soft limits, refresher stay as they are).
- Keep the existing test style and imports in ModelPolicyTest.kt.
