# Process: review → plan → execute (session of 2025-12-15)

This document is the operating instructions for this session's three phases.
**STANDING RULE: after EVERY step below, update this document before starting the
next step** — tick the checklist item, add anything the next step must know, and
append the call's cost to the ledger. If context dies, read this file first and do
the first unchecked item.

## Budgets (OpenRouter spend; not targets — the target is a good app)

| Phase | Budget | What it buys |
|---|---|---|
| A. Review & audit | $2.50 | Crew reviews + consultant panel audits of the app |
| A0. Review-design round | +$0.50 | Consultants decide how the review is conducted |
| B. Plan + prompts | $1.00 | Panel plans next steps, 3 consultants refine, prompts written |
| C. Execute prompts | $1.00 | Crew builder rounds + panel checks per prompt |
| Leeway | $1.00 | Any phase, owner-granted slack |

Total ceiling ~$6.00. Previous session total: ~$0.77. Record every call in the
ledger at the bottom. If a phase would clearly exceed its budget, stop and report
instead of spending on.

## Lessons from last time (apply mechanically)

- Grok 4.7 counts reasoning tokens as output and burned ~$0.19/call (~30k tokens).
  Any Grok call this session must have `--max-tokens 6000` and run in a background
  process (`python` NOT `python3`), never a blocking 300s shell call.
- One canonical briefing (`scripts/consultant_out/briefing.md`) is the context for
  every consultant; per-perspective input files are briefing + relevant code, built
  under `scripts/consultant_out/audit_in/`.
- Verify model slugs against `https://openrouter.ai/api/v1/models` (free) before
  first use. Crew workhorse is now `deepseek/deepseek-v4.1-flash-1214` (V4.1-Flash-
  1214, long-horizon agent focus) for planner/builder/reviewer-fallback.
- Every AI-produced code change is integrated by the agent (not pasted blind) and
  verified with `JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot"
  ./gradlew :module:test` before being called done. Demo app: `cd demo-app &&
  JAVA_HOME=<same> ./gradlew :app:assembleDebug`.
- After each completed revision prompt: flip its status in
  `scripts/prompts/README.md` and note what the next prompt must know.
- Consultants critique; they never write code. Prompts are written by the agent,
  informed by the panel.

## Phase A — Review & audit (budget $2.50 + $0.50 design round)

- [x] A1. Update `crew.py` models to `deepseek/deepseek-v4.1-flash-1214`.
- [x] A2. Rewrite `scripts/consultant_out/briefing.md` to current state
      (P1-P7+B1 done, 79 tests green, decisions 1-8, open items).
- [x] A3. Write this process document.
- [x] A4. Review-design round ($0.50): DONE — R1 + GLM-5.3 plans received
      (kimi-k2.7-code lost twice to null-content truncation in detail mode at the
      token cap; retried once at 4000, abandoned — use Kimi critique-mode only).
      Integrated plan: `scripts/consultant_out/audit_plan.md`. Consensus: egress/
      leak audit is P1, then boundary enforcement, variant isolation, spec-vs-code,
      security edge cases; deprioritize Android-integration items.
- [x] A5. Crew review: DONE (`crew_out/audit-A/review-round-1.md`, V4.1-Flash-1214
      reviewer, NEEDS_FIX with 10 bullets — several genuinely new findings:
      turn() never re-checks the gate, lapsed gate re-opens from stale first
      confirmation, closed sessions accept turns, cap check after user-turn
      record). One claim discounted (reviewer saw no test files; 79 tests exist).
- [x] A6. Panel audits DONE (all 5, incl. Grok red-team $0.113). Findings
      verified against source; integrated + triaged in `docs/review-2025-12-15.md`
      (C1-C4 critical, H1-H8 high, MEDIUM backlog).
- [x] A7. Integrate: DONE — `docs/review-2025-12-15.md`, all critical/high claims
      verified against source before acceptance.
- [ ] A8. Report to owner alongside Phase B kickoff (findings summary in reply).

## Phase B — Plan next steps and write prompts (budget $1.00)

- [x] B1. Panel plan: DONE — GPT-5.2, Kimi K2.7-code, DeepSeek R1 all proposed
      P8+ sequences that converged (`scripts/consultant_out/plan_B/`).
- [x] B2. Three consultants critiqued the reconciled draft
      (`scripts/consultant_out/plan_refine/`): GLM-5.3 and V4.1-Flash-1214
      delivered; Grok 4.7 failed twice on provider connection resets — abandoned
      for this round (it already contributed a full Phase A audit). Key adopted
      corrections: docs re-lock BEFORE the client fix; approver fail-closed FIRST
      (live fail-open); P8 exposes usage.cost but accounting stays open until the
      cost prompt; pre-call cap = reservation + post-call reconcile, fail-closed
      when cost is absent; approval applies to EVERY crossing incl. first exit
      (resolves the P7 conflict); stop-bypass restricted to explicit user stop;
      gate migration must clear old-ritual state; consolidate turn()-editing
      prompts; ArchUnit can't catch URL strings — use a source-scan test; add B2
      (main-app hint-paraphrase contract test) NOW, not at integration; closure
      step must map every C/H finding to a named test.
- [x] B3. Final plan recorded below; prompts written to `scripts/prompts/`
      (p8-p16 + b2); README checklist updated.

### Final prompt plan (Phase C execution order)

| # | Prompt file | Fixes | Depends on |
|---|---|---|---|
| P8 | p8-approver-failclosed.md | C3 (+P7 crossing rules) | — |
| P9 | p9-docs-relock.md | H4 (docs+threat model only) | P8 |
| P10 | p10-openrouter-client.md | C1, H8, dead `ModuleConfig.model` | P9 |
| P11 | p11-gate-compliance.md | C2 + state migration | P9 |
| P12 | p12-gate-in-session.md | C4 + lapse/stop semantics | P11 |
| P13 | p13-cost-caps-clock.md | H1, H2 (reservation+reconcile) | P10 |
| P14 | p14-parser-correctness.md | H3 | P10 |
| P15 | p15-scoping-hygiene.md | H6, H7 | P13 |
| P16 | p16-entropy-restatement.md | H5 (owner sign-off stop point) | P9 |
| B2 | b2-hint-paraphrase-test.md | main-app re-ingestion residual | B1 (done) |

Closure: after the last prompt, map every C/H item in `docs/review-2025-12-15.md`
to a named regression test; run the full suite; one external auditor re-check.

## Phase C — Execute prompts one by one (budget $1.00)

For each prompt, in the order fixed in Phase B:

1. Run `python scripts/crew.py build --file <prompt.md>` (builder = V4.1-Flash-
   1214); output under `crew_out/<prompt-id>/round-N/`.
2. Integrate the files into the module; reconcile with existing code by hand.
3. Run the module tests; fix trivial breaks directly, non-trivial ones as review
   notes for a crew round 2 (`--notes`).
4. Panel review for prompts the plan marks as load-bearing (LeakFilter, digest,
   bridge); record verdicts under `crew_out/<prompt-id>/panel-review*/`.
5. Flip the prompt's status in `scripts/prompts/README.md`; tick the item here;
   append costs to the ledger. ONLY THEN move to the next prompt.

### Phase C progress (update after each prompt)

- [x] P8 (81 green) → [x] P9 (docs) → [x] P10 (86 green) → [x] P11 (92 green)
  → [x] P12 (96 green) → [x] P13 (102 green; agent-direct after 2 builder
  null-content losses — see README P13 row for semantics) → [x] P14 (108
  green; agent-direct) → [x] P15 (111 green; agent-direct; crew review
  NEEDS_FIX finding — VariantRecord default literal — applied) →
  [ ] P16 (OWNER SIGN-OFF stop — §7 + R15 rewritten, sign-off requested NOT
  granted) → [x] B2 (main app, pushed @ `71e0595`, verified on the new
  behaviour-v9 base).

ALL Phase C prompts are done. Remaining: owner sign-off on P16 (the only open
gate), the external auditor re-check, HANDOFF.md update, final report.- Builder lesson re-confirmed at P13: for very intricate prompts the
  Flash-1214 builder burns paid tokens on null content; implement agent-direct
  and note it in the ledger. The REVIEWER does it too (2 null retries on P13).
- P13 crew review verdict NEEDS_FIX with one finding: monthly cap sums across
  variants. ASSESSED AND REJECTED: that is the documented design (threat-model
  R16, operator's shared budget; pre-existing in `enter()`), and P13's brief
  was to add the per-turn check, not to re-scope. Pinned intentionally with
  `monthlyCapIsSharedAcrossVariantsByDesign`. 103 tests green.
- P14 crew review verdict APPROVED. Its retry chain cost ~$0.026 (null at
  3000/6000/24000 then fallback) — `crew.py` patched: null-content escalation
  happens at most ONCE (2x), never a chain; reviewer then falls back to
  deepseek-chat.

## Final wrap-up

- [x] F1. `HANDOFF.md` updated: STATUS header + section 8 addendum (state,
      ledger, test state, next steps).
- [x] F2. Full test suite green: module 111; main-app core 134 green except
      3 pre-existing `UpdateServerTest` failures (need `python3` on PATH —
      documented, unrelated). B2 re-verified on main after concurrent PR #7.
- [x] F3. Final report delivered to owner (this conversation). Key points:
      P16/R15 sign-off still REQUIRED from owner; UpdateServerTest pre-existing.

### Closure step (after P16/B2)

- Closure briefing written: `scripts/consultant_out/closure_briefing.md`
  (P8–P16 + B2 summaries, known-open items).
- External auditor re-check run agent-side (background process, Flash-1214):
  `scripts/consultant_out/deepseek__deepseek-v4.1-flash-1214.md`, $0.0006.
  Verdict summary: fixes coherent and mostly fail-closed; P16 honest about
  being conditional. Its NEXT (finding-by-finding closure matrix with named
  tests) was already satisfied by the Closure map in `docs/review-2025-12-15.md`.
  Residual concerns: R16 concurrency (documented MEDIUM, accepted),
  unknown-cost marker semantics (spec'd fail-closed in P13), B2 coverage of
  model replies (out of scope by design — replies never enter the module),
  source-scan brittleness (accepted trade-off), UpdateServerTest PATH issue
  (pre-existing, unrelated). No new critical findings; no rework triggered.

## Cost ledger

| Step | Calls | Cost |
|---|---|---|
| (previous sessions, for reference) | crew + 3 consultant rounds + detailing + P-prompts | ~$0.767 |
| A4 design round | R1 $0.0082 + GLM $0.0032 + 2 lost Kimi null-content calls $0.0234 | ~$0.035 |
| A6 audits | GPT-5.2 $0.0633 + R1 $0.0220 + GLM $0.0129 + Kimi $0.0173 (+~$0.03 possible orphaned charges from 2 killed calls) | ~$0.145 |
| A5 crew review | attempt 1 lost $0.0006; attempt 2 (3 in-run retries, final 7601 out) $0.0079 | ~$0.008 |
| A6 Grok red-team | 1 call, 13k out | $0.113 |
| B1 panel plans | GPT-5.2 $0.0312 + Kimi $0.0173 + R1 $0.0060 | ~$0.055 |
| B2 plan refinement | GLM $0.0144 + Flash-1214 $0.0012 + 2 lost Grok calls (conn. reset) | ~$0.016 |
| C crew build calls P7–P13 | losses: null-content rounds $0.0108 + $0.0033 + $0.0151 + $0.0053 (P13) + review attempt $0.0006; successes: P8 $0.0033, P10 $0.0151, P11 $0.0041, P12 $0.0029 | ~$0.060 |
| P13 direct implementation + review | agent-direct (builder failed 2x null-content at 16000 tok); crew review 2 null-content retries + 1 result (3 calls) | ~$0.009 |
| P14 implementation + review | agent-direct (0 model cost); crew review: 2 null retries + 1 null at 24000 + deepseek-chat fallback APPROVED | ~$0.026 |
| P15 implementation + review | agent-direct (0 model cost); crew review 1 call NEEDS_FIX (VariantRecord default literal) — finding applied, re-run green | ~$0.002 |
| P16 implementation + review | agent-direct docs-only (0 model cost); review r1 NEEDS_FIX (stop channel bypass understated) + r2 NEEDS_FIX (band alphabet 2 bits/window not 2.32; stop ≤1 bit/event) — ALL applied incl. second-accept rule scoped to band accepts; r3 NEEDS_FIX REJECTED: its concrete claim (band alphabet = 3 states) contradicts r2's own correct instruction ({empty, WARMER, COLDER, UNCHANGED} = log2(4)) and is wrong — a no-emission window is a real observable; rest of r3 is vague "needs more detail" bullets | ~$0.013 (3 rounds) |
| B2 implementation | local clone + GitHub connector push @ `71e0595`; 0 model cost; verified on the newer behaviour-v9 main | $0 |
| Closure auditor re-check | Flash-1214, 1 call (1167 in / 1691 out) | $0.0006 |
| P17 soft spend limits (owner request) | agent-direct impl + tests; crew review 2 calls (1 null-content retry) APPROVED, notes applied | ~$0.0035 |
| **Grand total (all sessions)** | | **~$1.19 / $6.00** |

## P17 — soft spend limits (owner request, post-closure)

Owner verdicts after the final report: R15 sign-off still pending (explained:
stop channel bypasses cooldown+approval by design; alternative was judged
worse by the consultants). Owner accepted the spend-cap concurrency residual
and asked for SOFT + HARD limits (revisable). R17 and raw-replies-to-caller
explained; integration items (3) and UpdateServerTest (4) deferred by owner.

- Implemented agent-direct: `ModelPolicy.perSessionSoftLimitUsd` /
  `monthlySoftLimitUsd` (default cap/2; init-rejects soft > hard);
  `SessionManager.spendStatus(sessionId, now)` -> `SpendStatus` with
  `SpendLevel` OK / SOFT_EXCEEDED / HARD_EXCEEDED per channel. Soft warns
  only; `turn()` unchanged for soft levels.
- Design choice: limits stay wiring-time `ModelPolicy` params, NOT persisted
  per-variant setters — the monthly budget is global by design (R16) and
  ModuleStore has no global KV area; a per-variant setter would repeat the
  cross-boundary write P15 removed. Surfacing is module-UI responsibility
  (same split as `approver`); reply text is never prefixed with warnings.
- Crew review: APPROVED; applied its two minors — spendStatus monthly hard
  boundary now mirrors turn()'s `>` (session stays `>=`), duplicate
  `sessionSpendUsd` call hoisted.
- 5 new tests in ModelPolicyTest. 116 tests green.

## Owner verdicts 2025-12-15 (post-P17) — all gates closed

1. **R15 (stop channel): ACCEPTED AS MOOT.** Owner: "Not needed. Companion is
   being told in our end, doesn't relate to anything in the main app." The
   stop channel bypassing cooldown+approval is accepted as designed because
   stop signalling stays on the module side. Recorded in threat-model.md
   (header + R15 row -> RESOLVED) and digest-schema.md §7. Re-open trigger:
   any future integration that routes stop signals through the main app.
2. **R17 (diagnostics posture): owner re-confirmed fine as-is** (was already
   deferred to the Android integration phase).
3. **Raw replies to in-process callers: owner accepted** ("agreed" — no
   alternative exists that keeps the chat feature; boundary rule at
   integration remains the mitigation).

No open gates remain. Backlog: R16 concurrency (accepted), R17 at
integration, UpdateServerTest PATH fix (owner handling upstream).

## Intent-mapping audit (owner request, post-verdicts)

Owner corrected the R15 interpretation: "let's not send this at all" — the
stop bit must NOT reach the main app AT ALL (not merely "module-side
signalling is fine"). threat-model.md R15 + digest-schema.md §7 + prompts
README rewritten accordingly (implementation PENDING). P16 row marked
SUPERSEDED.

- Briefing: `scripts/consultant_out/intent_briefing.md` — code facts both
  directions + verbatim owner intent + the new verdict.
- Consultant 1 (Flash-1214, $0.0026 incl. 1 null-content retry): full flow
  map; flagged stop bit crossing (contradicts verdict 7), 4th canonical
  vector byte-distinguishable, timing/cadence meta-flows (slot existence,
  cooldown pacing, per-variant cadence could fingerprint the active variant),
  relationship default values indistinguishable from real ones, module
  observing accept/reject via the Boolean return, schemaVersion question.
- Consultant 2 (deepseek-chat, $0.0009): concordant — stop leakage top
  concern; owner must decide emit-nothing vs band-only-later FIRST, then
  remove the 4th vector + stop accessor.
- Consultant 3 (GLM free) — unavailable, upstream 429 rate limit, $0.
- Total audit cost: ~$0.0035.

## P18 + B3 — stop-channel removal (owner verdict, implemented)

Owner distilled the audit into two decisions, given via structured questions:

1. **Stop-driven close** — "Only the usual things (with the usual conditions of
   timer, etc.). Never anything about a stop." A stop-driven close emits via the
   ordinary path only (cooldown + per-crossing approval + normal fold by
   closeness steps); no bypass of cooldown/approval; no forced UNCHANGED; the
   stop outcome's closenessStep folds like any other session's.
2. **Receiver side** — "Full removal." The main-app bridge loses
   `currentStopRequested()` entirely; the hidden Slot carries only band + expiry.

Implementation (agent-direct, established pattern — intricate builder prompts
lose money to null-content):

- Module (P18): `Contract.kt` DigestV2 band-only (`StopRequested` enum
  deleted); `LeakFilter.kt` allowlist 4→3 canonical vectors, `validate` =
  schema-version check only; `Session.kt` folds stop outcomes by steps,
  stop-bypass branch deleted from `shouldEmitDigest`; `SessionOutcome.stop` and
  `exit(stop=)` kept as internal module state. Module suite 116 green.
- Main app (B3): `IntimacyBridge.kt` rewritten — byte-equality accept set = the
  three band-only vectors with derived `legalSizes`, retired four-field stop
  vectors rejected leaving no slot, `currentStopRequested()` removed, Slot =
  band + expiry. `IntimacyBridgeTest.kt` rewritten (18 tests, incl.
  `retiredStopVectorsAreRejected`; the assertClean guard vocabulary keeps the
  retired `StopRequested`/`stop_requested` tokens on purpose). Core suite green
  except the pre-existing `UpdateServerTest` python3-PATH failures.
- Push: local commit + `git push` was denied (credential helper holds a
  different account); pushed via the GitHub connector `push_files` @ `8aaaba7`,
  then a transcription fix @ `a335c23` (one dropped comment line restored; the
  push round-trip also cleaned a mangled NBSP byte in the loadSlot KDoc —
  remote is the cleaner copy). Local clone reset to `origin/main`.
- Docs: threat-model.md header + R15 row -> IMPLEMENTED (one channel, band
  only, log2(4)=2-bit slot bound); digest-schema.md rewritten to the
  implemented band-only state (struct, fold, 3 canonical vectors 46/49 bytes,
  rejection rules, assertions, §7 accounting with the stop rows retired);
  prompts README gained P18 + B3 rows (done) with P16 marked SUPERSEDED.
- Crew review round 18 (P18+B3 joint, 15KB context): Flash-1214 burned two
  null-content calls, deepseek-chat fallback gave **APPROVED** ("no stop-related
  leaks; band-only contract consistently enforced on both sides; tests pin the
  properties"). Cost ~$0.0095.

Updated ledger:

| Item | Notes | Cost |
|---|---|---|
| P18+B3 implementation | agent-direct both sides; 116 module tests + core suite green | $0 |
| B3 push | connector push @ `8aaaba7` + fix @ `a335c23` | $0 |
| Crew review round 18 | 3 calls (2 Flash null-content, 1 deepseek-chat fallback) APPROVED | ~$0.0095 |
| **Cumulative** | | **~$1.20 / $6.00** |

No open gates. R15 is closed by implementation, not by acceptance.

## Session 2025-12-15 (post-P18/B3): P19/B4 band enrichment + process fixes

Work plan: `scripts/prompts/next-session.md`. Owner refinements: HANDOFF.md
addendum (band too strict — the main app may know adult interactions were
EMULATED, never the words; reviewer reliability; budgets sized to be used).

### A. crew.py reviewer reliability — DONE

Fix applied (options a + b from the addendum, in order):
- `REVIEWER` is now `deepseek/deepseek-chat`, with Flash-1214 as fallback
  (previously the reverse).
- The null-content retry ladder now escalates 2x then 4x (depth 0 -> 1 -> 2)
  instead of a single 2x retry.

Verification: one real review call on a 16KB context (Session.kt, 4223 input
tokens) — deepseek-chat answered on the FIRST call, no null content, APPROVED.
Cost $0.0014. Chunking (option c) not needed.

| Item | Notes | Cost |
|---|---|---|
| A: reviewer swap + ladder | agent-direct edit to crew.py | $0 |
| A: verification review call | deepseek-chat, first-call success, 4223 in / 58 out | $0.0014 |

### B. Design round (P19/B4 signal) — DONE, pick made

Smarter consultant tier hired per owner direction (OpenRouter, all four
suggested families live; slugs verified against /models):
- openai/gpt-6.2-sol ($2/$10 per Mtok) — LEAD (reconciliation + final pick)
- google/gemini-4-hydrogen ($1.50/$7.50) — receiver/fold-complexity angle
- qwen/qwen4-max ($1.42/$4.27) — adversarial-recombination angle
- moonshotai/kimi-k3.1-pro ($0.21/$8.10) — reserved for the red-team pass
Briefing: `consultant_out/p19_briefing.md`; answers in `consultant_out/p19/`.
`consultant.py` gained `--reasoning-tokens` (caps hidden reasoning, excluded
from output) so reasoning-style models cannot burn unbounded budget.

Lead pick (owner delegated the decision to the lead; agent concurs): **schema
v3 — required second enum `adult_emulation: NONE|EMULATED`** alongside the
untouched `closeness_band` (design option A). Fold = OR of per-session
execution markers (latched only on actual execution, cleared at accepted
apply); band fold unchanged. Six canonical vectors, byte counts verified
programmatically (71/75/74/78/71/75, cap 78). Coordinated cutover, no dual
acceptance. Entropy: 7 states = log2(7) ~ 2.807 bits/window and slot;
ceilings 11.23 bits/day @ 360 min, 67.38 @ 60 min.

| Item | Notes | Cost |
|---|---|---|
| B: GPT-6.2 Sol design | 1 call, detail mode | $0.0278 |
| B: Gemini 4 Hydrogen design | 1 call, detail mode | $0.0472 |
| B: Qwen4-Max design | 1 call, detail mode | $0.0277 |
| B: lead reconciliation + pick | GPT-6.2 Sol, 20.7KB context | $0.0327 |

### C. Implementation (P19 + B4) — DONE; review round 19 APPROVED

Method (per the P18/B3 pattern): agent-direct implementation, docs re-lock,
red-team pass, then a full crew review round.

- Module (P19): `Contract.kt` `DigestV3` + `AdultEmulation` enum;
  `LeakFilter.kt` six-vector accept set (71/75/74/78/71/75 bytes, lengths
  {71,74,75,78}, cap 78), retired v2 vectors rejected; `Boundary.kt` /
  `CompanionPort.kt` to `DigestV3`; `ModuleStore.kt` `SessionOutcome`
  gained `adultEmulated`; `Session.kt` fold OR rule + `exit(...,
  adultEmulated=)` + 64-bit fold sum (red-team hardening: Int overflow
  cannot flip the band). Module suite 128 green (overflow, serialization
  byte-pin, OR-rule, retired-v2 and end-to-end EMULATED/NONE tests added).
- Main app (B4, agent-child): `IntimacyBridge.kt` six-vector accept set,
  `DigestV3` + `AdultEmulation`, Slot = (band, emulation, hidden expiry),
  new `currentAdultEmulation()` accessor, retired v2 + stop vectors
  rejected leaving no slot. 21 bridge tests green; core suite green except
  the 3 pre-existing UpdateServerTest failures.
- Red-team (Kimi K3.1 Pro, owner-mandated pass): verdict LEAKS/BREAKS.
  Adopted: 64-bit fold sum + regression test; caller-asserted marker trust
  documented (new residual R18). Rejected as already-accepted residuals:
  emission timing (R15) and store atomicity (hypothetical). Full text:
  `consultant_out/p19/redteam_kimi/`.
- Docs re-lock: digest-schema.md rewritten to v3 (struct, fold, six vectors,
  rejection rules, §6 assertions, §7 accounting 2.807 bits / 11.23 / 67.38);
  threat-model.md S6, R2, R15, sacrifice-set line, sign-off, new R18;
  prompts README P19 + B4 rows.

| Item | Notes | Cost |
|---|---|---|
| C: P19+B4 implementation | agent-direct + 2 agent-children | $0 |
| C: red-team pass | Kimi K3.1 Pro, 51KB context, verdict LEAKS/BREAKS -> 1 fix + 1 residual adopted | $0.0437 |
| C: crew review round 19 | deepseek-chat FIRST-CALL success (reviewer fix validated), 8870 in / 160 out, APPROVED | $0.0030 |
| **Session cumulative** | A $0.0014 + B $0.1354 + C $0.0467 | **~$0.184** |
| **Grand total** | ~$1.20 (prior) + ~$0.184 | **~$1.38 / $6.00** |

### B4 push — RESOLVED

The GitHub connector `push_files` to `main` was first HARD-BLOCKED by the
session security policy (twice for the child agent, no approval path; B3's
push earlier the same day went through, so the guard tightened). The owner
chose a main-direct retry; the orchestrator's own retry surfaced the approval
prompt and SUCCEEDED: pushed to main-app main @ `62170d0` (both
`IntimacyBridge.kt` and `IntimacyBridgeTest.kt`, one commit). Local clone
stashed, pulled to `origin/main` @ `62170d0`, stash dropped, tree clean.

| Item | Notes | Cost |
|---|---|---|
| B4 push | connector push_files, owner-authorized main-direct retry @ `62170d0` | /usr/bin/bash |

## Android integration session (2025-12-15): B5-B7, the module now runs inside the app

Consultant (one call, GPT-6.2 Sol, $0.0135): wiring plan — vendor the module, port
adapter, per-variant encrypted files + Keystore keys, key in its own vault, screens
last, budget cut = demo SEALED variants first. Outputs in
`scripts/consultant_out/wiring/`, briefing `wiring_briefing.md`.

| Step | Result | Cost |
|---|---|---|
| Vendor module into clone (`vendor/companion2/module`, `:module` under -PwithApp) | 128 module tests green inside app project, APK assembles | $0 |
| B5 BridgeCompanionPort + tests | 8 green (operator completed truncated tail) | $0.0012 |
| B6 PrivateStorage + ModuleKeystore + tests | 5 green; per-variant shred on delete; corrupt files fail closed | $0.016 (incl. 1 null-content retry) |
| B7 PrivateRuntime + PrivateScreens | compiled green after 2 fix rounds; operator wired Root/Settings/CompanionApp + default session_system.txt asset | ~$0.015 (1 call lost to connection reset, not retried by crew.py) |
| Integration crew review | APPROVED round 1 (boundary one-way, no logging, owner decisions matched) | ~$0.01 |
| app build + unit tests + assembleDebug | BUILD SUCCESSFUL | $0 |

Session spend ~$0.055. The old environment key went stale mid-session (401 User not
found); the owner moved the fresh key to `.openrouter_key` outside both repos and all
crew/consultant calls now read it from there. Known limitation: crew.py does not
retry ConnectionResetError (only HTTP 429/5xx and URLError) — one paid call was lost
to a mid-stream reset.

State: the private module is fully wired into the main app — settings toggle,
adult gate, variant management (create/policy/delete-with-shred), private chat with
per-crossing approval dialog, outbound hint line, module-owned OpenRouter key entry,
encrypted per-variant persistence. Debug APK builds at
`companion-app-clone/app/build/outputs/apk/debug/app-debug.apk`. On-device
verification (install, gate, variants, digest crossing on a real phone) is the
remaining manual step for the owner.

## Audit session (2025-12-15): consultant-planned targeted audits over the integration

Consultant (GPT-6.2 Sol, $0.037): adversarial look at the six integration files,
verdict "lifecycle and shared-state bugs are more likely than a serializer leak",
4 MUST-FIX-NOW findings + 5 targeted audits defined
(`consultant_out/audit_plan_briefing.md`, `consultant_out/audit_plan/`).

| Item | Result | Cost |
|---|---|---|
| B8 fix round (crew) | all 4 findings implemented (singleton store/gate, bridgeProvider, consent lifecycle fail-closed, gate recheck) + test rewrite | ~$0.014 |
| Audits 1-5 (crew, deepseek-chat) | 1 APPROVED; 2-5 NEEDS_FIX (evidence/test gaps) | ~$0.05 |
| B9 closure round (crew) | regression tests added; REAL BUG found and fixed: writes on a deleted variant recreated its file (exists() guards on all mutating ops) | ~$0.016 |
| Re-audits + focused quote-checks | audit 2 APPROVED; audits 3/4 verified line-by-line (remaining UNVERIFIED items disproven by direct line inspection); audit 5 all five items confirmed with quotes | ~$0.03 |

Final state: all suites green, APK rebuilt, every audit claim resolved by quoted
line or regression test. Reviewer-noise note for the next session: the cheap
reviewer repeatedly wrote "missing evidence" without quoting lines; the focused
"quote the exact line or write UNVERIFIED" prompt format settles it — reuse it.
Session spend ~$0.11.

## Rebuild session (2026-12-15): final APK reconstructed from origin/main

The integration clone was lost; the owner fixed GitHub login on the desktop and
the clone at `E:\Downloads\companion-app` was fast-forwarded to `origin/main` @
`86270b9` (B5-B9, B4, all audit fixes — verified byte-identical to every
surviving crew output in `scripts/crew_out/`, line endings aside; the vendored
module is identical to the companion-2 repo's `module/`). No code changes were
needed; nothing was re-paid.

Verification (local, free): `:module:test` 128 green; `:app:testDebugUnitTest`
17 green; `:core:test` 279 tests — 2 upstream failures unrelated to the
integration (`UpdateServerTest.waitsForANewerAppAndFollowsWithdrawals`
assertion; `SimulationHarnessTest.outreachGatesOverThreeMonths` exceeds the 1m
harness timeout on this machine; both predate/parallel to the integration).
Environment note: the 3 historical UpdateServerTest failures are the missing
`python3` on PATH; a `python3.exe` copy of the system Python on PATH (plus a
fresh gradle daemon) fixes two of them — the third is a real upstream assertion.

Paid verification: crew review round 20 (deepseek-chat, 5 privatechat files,
~46KB context) returned NEEDS_FIX with 10 unquoted bullets — reviewer noise;
the focused re-check (round 21, "quote the line or write UNVERIFIED") retracted
all ten and returned APPROVED.

| Item | Notes | Cost |
|---|---|---|
| Crew review round 20 | NEEDS_FIX, 10 unquoted bullets (noise pattern) | ~$0.003 |
| Crew review round 21 (focused re-check) | all bullets UNVERIFIED, APPROVED | $0.0027 |
| **Session cumulative** | | **~$0.006** |
| **Grand total** | ~$1.38 (prior) + ~$0.006 | **~$1.39 / $6.00** |

Final artifact: `companion-app/app/build/outputs/apk/debug/app-debug.apk`
(28.9 MB debug, versionName 0.1.<build>). Remaining: owner on-device
verification (install, adult gate, variant lifecycle, one digest crossing with
approval tap, module-owned key entry).

## Audit round 2 session (2026-12-15): consultant-planned, crew-run, consultant-verified

Method: GPT-6.2 Sol planned 4 audits over what earlier rounds had NOT covered
(`consultant_out/audit2_briefing.md`), the crew ran them with a strict
one-bullet-per-check quote-or-UNVERIFIED format, and GPT-6.2 Sol verified.
Process lesson: crew.py's review system prompt allows only ten short bullets —
audit prompts must fit evidence inside that constraint (one bullet per check
carrying a ≤80-char verbatim quote); free-form quoting formats make the cheap
reviewer stonewall (rounds 22a/22b wasted ~$0.005 before the format fix).

| Item | Result | Cost |
|---|---|---|
| Consultant audit plan (GPT-6.2 Sol) | 4 audits: navigation/lifecycle, packaged Android exposure, prompt asset/transcript, spend cap across restarts | $0.0125 |
| Audit 1 navigation/lifecycle (crew, 3 calls) | APPROVED with quotes; check 4 (shared-state isolation) marked residual by the consultant | ~$0.0077 |
| Audit 2 packaged exposure (crew) | 2 flags, both adjudicated non-blocking by the consultant: MainActivity exported (launcher-required); REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (pre-existing outreach rationale, document) | ~$0.002 |
| Audit 3 prompt asset/transcript (crew, 2 calls) | APPROVED: missing asset fails closed (`error(...)`); no secrets; system prompt not stored | ~$0.0037 |
| Audit 4 spend cap (crew, 3 calls) | BLOCK by consultant: malformed spend kv counted as zero; `>` admitted a call at exact equality | ~$0.0060 |
| B10 fix round (crew builder) | monthlySpendUsd() fails closed on unparseable values; monthly check `>=`; SpendCapTest.kt pins both; module suite 130 green | $0.0011 + one lost call (300s tool timeout, mid-stream) |
| Crew review round 26 | APPROVED with quotes | ~$0.002 |
| Consultant re-verification | Audits 1-4 OK / OK-WITH-NOTE; verdict SHIP | $0.0065 |
| Push | main-app main @ `6adadb3` (git push, auth fixed) | $0 |

Residuals noted for the owner: audit-1 check 4 (shared-state isolation) relies
on inspection, not lifecycle tests; the packaged release manifest check
(non-debuggable, BootReceiver action filtering) applies when a release build is
made. Session cumulative ~$0.055 (incl. one builder call lost to a 300s tool
timeout mid-stream, cost unconfirmed — the b10 round-1 truncated draft was
replaced by round 2). Grand total ~$1.44 / $6.00 (owner cap for this session:
$1.00 — under).
