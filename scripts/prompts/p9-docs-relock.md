# P9 — Docs factual re-lock (docs + threat model only, no code)

Repo: companion-2. Prerequisites: P8 (merged first so the approval rules cited
below are already true). Fixes `docs/review-2025-12-15.md` H4 (the "locked"
specs contradict the implementation).

## Task — docs only, exactly these edits

1. `docs/contract.md`:
   - Purge ALL ISO-week gate language (weekly digest, Monday 00:00 emission);
     replace with the per-variant cooldown gate (60–360 min, default 360) +
     per-crossing approval tap + explicit-user-stop bypass, per owner
     decision 7 (P7 session) and `docs/digest-schema.md` section 3.
   - The model-policy section must say the fallback chain, ZDR verification,
     ToS-reviewed allowlist growth, and quality threshold are BUILT-AS-TODO
     machinery (a weekly refresh REPORT exists; rotation is off in v1). Do not
     describe them as existing enforcement.
   - Align the "what v1's digest does NOT carry" field list with
     `docs/digest-schema.md`'s reject list (the two docs currently disagree;
     digest-schema.md is authoritative).
2. `docs/digest-schema.md`:
   - Section 2 headline and any remaining "week-folded aggregate" text ->
     cooldown-window fold (outcomes since the last accept fold into ONE
     digest; stop dominance unchanged).
   - Rewrite assertions 8 and 11 (both still describe second-accept-in-ISO-week
     and a Tuesday/Monday fold test) as cooldown-window equivalents: second
     accept inside one cooldown window is rejected with the slot unchanged;
     window expiry = accept + cooldown, silent, no tombstone.
3. `docs/threat-model.md`:
   - Add R16 (candidate): monthly-budget check in `enter()` has no concurrency
     isolation; accepted residual for a single-user device until integration.
   - Add R17 (candidate): non-digest egress posture (logs, crash reporting,
     backup/device transfer, screenshots/recents, IME) unmitigated until the
     Android integration phase; a diagnostics/crash-reporter policy doc is
     required before any release build.
   - Note the `LeakFilter.parse` vs docs' `validate` naming drift (code uses
     `parse`; docs say `validate` — pick `parse` as canonical and note it).
   - Add the boundary distinction: `SessionManager.turn(): String` returns raw
     model replies on the module's OWN chat surface; the four-vector digest rule
     governs the main-app boundary only. One paragraph, explicit.

## Constraints

No code changes, no test changes. Keep the docs' existing structure and tone.
Do not touch the section 7 entropy argument (P16 owns it). Strict-model-safe
language.
