# P14 — OpenRouter models parser: units + failure semantics

Repo: companion-2. Prerequisites: P10 (client now OpenRouter-based).
Fixes `docs/review-2025-12-15.md` H3.

## Problem (verified)

`parseOpenRouterModels` stores OpenRouter's PER-TOKEN prices (e.g.
`"0.00000015"`) in fields named `usdPerMillionPrompt`/`usdPerMillionCompletion`
— off by 1e6 — and swallows every exception into `emptyList()`, so "malformed
response" is indistinguishable from "no models listed" or "pinned model
missing".

## Task

1. Normalize units in `parseOpenRouterModels` (`ModelPolicy.kt`): multiply the
   per-token strings by 1e6 so `ModelPricing.usdPerMillionPrompt/Completion`
   genuinely hold dollars-per-million (e.g. 0.15, 0.60 for DeepSeek
   V4.1-Flash-1214). The refresher report then prints correct numbers.
2. Distinguish failures from empty results: change the return to a sealed
   result — `Parsed(models: List<ModelPricing>)` | `Malformed(reason: String)` —
   or add an out-param; keep it a pure function (no logging, no I/O). JSON
   that parses but has no usable entries is `Parsed(emptyList())`; a throw or
   structurally wrong JSON is `Malformed`.
3. `ModelPolicyRefresher.weeklyRefreshReport` surfaces the difference: a
   `Malformed` result produces a report line stating the refresh FAILED (with
   the short reason), not a report that quietly omits pricing.

## Tests

- Unit conversion: a known OpenRouter-shaped payload yields per-million
  values (assert exact numbers for one entry).
- Malformed JSON -> Malformed with a short reason; JSON array with junk
  entries -> Parsed with the usable subset or emptyList (state which, and
  test it); empty data array -> Parsed(emptyList()).
- Refresher report: malformed input -> report contains an explicit failure
  line; pinned-model-missing warning unchanged.

## Constraints

JVM only, `./gradlew :module:test` green. Update `ModelPolicyTest` to the new
semantics (rewrite, don't delete). Do not touch `Session.kt`, the client, or
the allowlist enforcement. Strict-model-safe language.
