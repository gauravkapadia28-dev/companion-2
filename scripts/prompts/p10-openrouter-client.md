# P10 — OpenRouter-only model client + exception hygiene

Repo: companion-2. Prerequisites: P9 (docs now describe the real policy).
Fixes `docs/review-2025-12-15.md` C1 (owner decision 4 breach) and H8.

## Source of truth

Owner decision 4: model access is OpenRouter-only, never vendor-direct. The
module uses its OWN OpenRouter key. `ModelPolicy.openRouterBaseUrl` already
exists and is currently unused by the client.

## Task

1. Replace `DeepSeekClient` (in `ModelClient.kt`) with `OpenRouterClient`:
   - URL: `ModelPolicy.openRouterBaseUrl` + `/chat/completions` (default
     `https://openrouter.ai/api/v1`). Same chat-completions request shape
     (model, messages, max_tokens, temperature); Authorization Bearer header.
   - Cost: read `usage.cost` (USD, number) from the OpenRouter response into
     `ModelReply.costUsd`. If absent, set `costUsd` to `-1.0` as an explicit
     "unknown" marker (P13 turns this fail-closed; do NOT estimate here and do
     NOT change any accounting logic in this prompt — H1 stays open until P13).
     Remove the hardcoded `usdPerMillion*` pricing params.
   - Keep `ModelClient` interface and `ModelReply` shape unchanged.
2. Exception hygiene (H8): `ModelException` stops carrying raw upstream bodies.
   Keep `status`; replace `body` with a short classified reason (e.g. first
   line / error code field of the response, max ~120 chars) and never include
   message text. Thrown messages must not contain session ids, variant ids, or
   prompt/reply content. If a debugging escape hatch is wanted, add a separate
   `debugBody: String?` that is only populated when an explicit
   `captureDebugBodies: Boolean = false` constructor flag is set.
3. Delete the now-dead `ModuleConfig.model` field (P6 noted it as kept-until-
   integration; the session path uses `policy.pinnedModel`). Keep
   `ModuleConfig.maxTokens`/`temperature`.
4. Remove/replace the `DeepSeekClient` name everywhere (tests, factories).

## Tests

- Request construction: URL host is the OpenRouter base url, Bearer header
  present, model from the argument (mock the HTTP layer as the existing
  `ModelClientTest` does).
- `usage.cost` parsed into `ModelReply.costUsd`; missing `usage.cost` -> `-1.0`.
- Source-scan regression test (this is the real guard — ArchUnit cannot see
  URL strings): scan module main sources for vendor-direct endpoints
  (`api.deepseek.com`, `api.openai.com`, `api.anthropic.com`, `api.moonshot.cn`,
  `dashscope`, `generativelanguage`) and fail if any appears outside this
  test's own constants; additionally assert `OpenRouterClient` is the only
  `ModelClient` implementation in main sources.
- Exception hygiene: a 400 response with a huge body produces a short reason,
  no prompt/reply/id content in the message, and `debugBody == null` by default.

## Constraints

JVM only, `./gradlew :module:test` green. Existing `ModelClientTest` cases must
be rewritten to the new client (not deleted). Do not touch `Session.kt`
accounting, `ModelPolicy` fields other than reading `openRouterBaseUrl`.
Strict-model-safe language.
