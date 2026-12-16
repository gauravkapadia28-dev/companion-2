# CHAT-08 — app runtime serves memory_summary.txt + bundled summary template

The module's `PromptPack` now optionally reads `memory_summary.txt`; the app must supply it (files-dir override,
then bundled asset) like it does for `session_system.txt`. No module changes.

## Files (output both, complete)

1. `demo-app/app/src/main/assets/companion2/memory_summary.txt` (new plain-text file, this exact content):
```
You are {{persona}}. Below is a private conversation you just had. Write a short memory note for yourself —
two or three plain sentences about what happened and how it felt, so you remember it later. Do not quote
the conversation and do not mention that you are summarizing it.

{{transcript}}
```
2. `demo-app/app/src/main/java/com/companion2/app/privatechat/PrivateRuntime.kt`
   - Add `const val MEMORY_SUMMARY_FILE = "memory_summary.txt"` next to `SYSTEM_PROMPT_FILE`.
   - `promptPack()` must return `PromptPack { name -> promptText(name) }` where
     `private fun promptText(name: String): String?` returns the files-dir override
     (`File(privateStoreDir(context), name)` if it is a file, read with runCatching) else the bundled asset
     (`context.assets.open("companion2/$name")`, runCatching) else null — for any name passed in.
   - `systemPrompt()` should reuse that same helper for `SYSTEM_PROMPT_FILE` (behaviour unchanged for
     `session_system.txt`; `saveSystemPrompt` still writes the files-dir override for `session_system.txt`).
   - Change nothing else (stores, intake, keys, manager(...) stay as they are).

## Rules
- Output only those two files, complete, in the standard `--- FILE: <path> ---` blocks.
- Do not change `session_system.txt` or any bridge file (`share/*`, manifest, Intake).
