# HANDOFF — companion-2 working state (session handoff document)

Read this fully before acting. It is the complete state of the project as of the end
of the planning/audit session. Repo root: `E:\Downloads\companion-2-main\companion-2-main`.

> **STATUS (post-revision session, 2025-12-15).** Sections 5–7 below predate the
> revision sessions and are kept for history. Current state: ALL revision prompts
> P1–P18 and B1–B3 are DONE. Every C1–C4 and H1–H8 audit finding is fixed with
> named regression tests (closure map in `docs/review-2025-12-15.md`). Module suite
> 116 green; main-app core 134 green except 3 pre-existing `UpdateServerTest`
> failures that need `python3` on PATH (this machine has `python`, unrelated to us).
> NO open gates. R15 is CLOSED BY IMPLEMENTATION (owner's corrected verdict:
> the stop bit must never reach the main app at all — P18 removed it on the
> module side, B3 removed it on the main-app side; crew review round 18
> APPROVED; B3 pushed to main-app main @ `a335c23`). R17 re-confirmed fine
> as-is; raw replies to in-process callers accepted. Cost ledger total now
> ~$1.20 of $6.00 (see section 8 addendum). Full process log:
> `docs/process-review-plan-build.md`.
> Prompt checklist: `scripts/prompts/README.md` (all rows marked done).

## 1. Project in one paragraph

`companion-2` is a private, adult-oriented companion-mode module for a personal
companion chat app (single user, own device, own API keys). The module receives a
frozen snapshot from the main app through `CompanionPort`/`IntimacyBridge`, runs
private sessions (its own store, own OpenRouter key), and returns at most a filtered
digest. A UI prototype lives in `demo-app/`; the AI build pipeline lives in
`scripts/`. The real integration has NOT been started.

## 2. Environment (this machine)

- JDK 17 (Temurin): `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot`.
  Do NOT use Android Studio's bundled JBR (`25.0.4.1`) — Kotlin 2.1 cannot parse
  that version string and compilation fails with `IllegalArgumentException: 25.0.4.1`.
- Android SDK: `C:\Users\Chinmay\AppData\Local\Android\Sdk` (cmdline-tools,
  platform-35, build-tools 35.0.0, platform-tools; licenses accepted).
- `OPENROUTER_API_KEY` is set in the user environment.
- Module tests: `JAVA_HOME=/c/Program\ Files/Eclipse\ Adoptium/jdk-17.0.21.10002-hotspot ./gradlew :module:test`
- Demo app build: `cd demo-app && JAVA_HOME=<same jdk> ./gradlew :app:assembleDebug`
  (last verified: BUILD SUCCESSFUL, APK at `demo-app/app/build/outputs/apk/debug/`).
- Python is `python` (3.13), NOT `python3`.

## 3. Tooling in scripts/

- `crew.py` — cheap plan/build/review crew (DeepSeek + free GLM reviewer with
  DeepSeek fallback). Patched twice: output outside `crew_out` is saved flattened
  (never silently dropped), and `review` creates its output dir before writing.
- `consultant.py` — one-shot consultant calls. Usage:
  `python consultant.py --model <id> --in consultant_out/briefing.md --out consultant_out/r<N> --max-tokens 5000 --focus "<one neutral sentence>"`.
  UTF-8-safe stdout. Same briefing to all models; the `--focus` sentence is the only
  per-model difference. Critique only — consultants never write code.
- Consultant outputs are in `consultant_out/` (round 1: root files; round 2: `r2/`;
  round 3: `r3/`). The briefing (intent + design contract + decisions) is
  `consultant_out/briefing.md` — kept current; it is the canonical context sent to
  consultants.

## 4. Owner decisions (all confirmed — treat as fixed requirements)

1. Exactly ONE companion, inherited from the main app (`CharacterCard`, `Memory`,
   `Store` types). The module never creates/lists/manages characters.
2. **Companion variants are a v1 core feature**: alternate private personas of the
   one main-app companion. Each variant has its own session data in ModuleStore and
   its own outbound policy: SEALED, DIGEST, or nothing. Prototype character screens
   will be rebuilt as variant management (owner said leave the prototype files in
   place for now — do not delete).
3. **Digest is wide by owner choice**: the main app's companion may know that
   private sessions happen. Digest may carry presence-level facts (session held,
   coarse tone/relationship signals) but must structurally exclude all descriptive
   content. Owner: "spicy can be 'did something only adults do'" — even the fact is
   sensitive. LeakFilter is the most load-bearing component.
4. **Unlock gate simplified**: single adult confirmation (the two-confirmations-
   a-day-apart ritual is removed). The 30-day expiry is KEPT — final owner call
   made in the detailing session.
5. **Model access: OpenRouter-only, never vendor-direct.** Module-owned OpenRouter
   key. Unrestricted models only; rotate across models/tasks; prefer
   zero-data-retention providers; weekly refresh from OpenRouter's `/models` API
   picking cheapest above a performance threshold. Consultants' caveat: define
   "unrestricted" via a provider/model allowlist with ToS review, define the quality
   metric, add fallback chain + cost caps, and do NOT enable auto-rotation in v1
   (pin one good model first; build the machinery, switch on later).
6. **The module keeps its own private memory of sessions (required).** Main-app
   memories are read-only via chosen memories in the snapshot; module memories never
   leave the module.
7. LeakFilter design doc: `docs/leakfilter.md` (draft). Integration test plan:
   `docs/integration-test-plan.md` (draft). Both predate decision 3 and need
   updating for the wide digest and per-variant policies.
8. **Fast covert cadence (P7 session):** weekly is too slow for the main app's
   realism loop. The ISO-week digest gate is REPLACED by a per-conversation
   (per-variant) **cooldown of 60–360 minutes, owner-adjustable, default 360**;
   every crossing additionally requires an explicit **per-crossing approval
   tap** in the module; there are NO exceptions (the retired stop bypass was
   removed by P18). The wire format is band-only (three canonical vectors, no
   timestamps — amended by P18/B3). The
   timing-channel residual is accepted deliberately (R15 in
   docs/threat-model.md). Owner intent note: the digest exists to feed the main
   app's realism emulation (covert acknowledgement of emulated intimacy); the
   band is the realism signal, timestamps stay out, and nothing about a stop
   crosses (owner verdict, final). Deep behavior
   customization of the companion (JanitorAI-style realism settings) is the P6
   expansion, detailed when the panel expands.

## 5. Key audit findings (3 rounds, full texts in scripts/consultant_out/)

Round 3 audits (`r3/`) are the current ones. Critical findings to carry forward:

- **Digest re-ingestion hole (Grok)**: a DIGEST variant's output can be selected
  back into another variant's snapshot — module-originated facts must be excluded
  from all snapshots or SEALED variants are not sealed.
- **"Presence is content" (GPT-5.2)**: session frequency/escalation is inferable
  from bland signals over time; the digest schema needs coarse bucketing and a
  proof fields can't be recombined into description.
- **Deletion must be crypto-shred (Grok)**: per-variant encryption keys in Android
  Keystore; destroying the key is the delete. Row deletes leave SQLite WAL/freelist,
  Android Auto Backup, recents, logcat intact. Credential-encrypted storage;
  backup/device-transfer exclusion for the module directory.
- **Contract is stale (Grok, GPT-5.2)**: `docs/contract.md` and README still say
  DeepSeek-direct and two-step gate. REWRITE THE CONTRACT BEFORE WIRING THE BRIDGE.
- **"One-way by construction" is not real in-process (Grok)**: enforce the boundary
  with a build-time dependency rule (ArchUnit/Konsist: module cannot import app
  storage/keys/OpenRouter client) plus the JVM contract suite in
  `docs/integration-test-plan.md`. Injected Clock for gate tests.
- **Model policy needs specification (Kimi)**: allowlist/blocklist with ToS review,
  quality metric, fallback chain, budget caps, ZDR verification, no auto-rotation
  in v1.
- **Threat model missing (GPT-5.2)**: define the adversary and what "privacy" means
  (no explicit-content leaks vs plausible deniability), plus logs/crash/backup/
  keyboard/notification posture.

## 6. Cost ledger (OpenRouter)

- Crew runs + crew review: ~$0.012
- Consultant round 1 (Kimi + GPT-5.2): $0.0196
- Consultant round 2 (Kimi, GPT-5.2, Grok 4.7, R1): $0.0522
- Consultant round 3 (same panel, revised briefing): $0.0574
- Detailing phase (owner option C, full panel): GPT-5.2 digest $0.0816 +
  GPT-5.2 threat $0.0908 + Grok digest $0.1820 + Grok threat $0.1949 = **$0.5493**
- **Total: ~$0.690 — ~$0.19 OVER the $0.5 consultant budget.** Owner approved
  the overrun knowingly (chose the 10k-token output cap; Grok counts reasoning
  tokens as output and generated ~30k per call). Owner should check the
  OpenRouter dashboard for possible orphaned charges from the two Grok calls
  killed at a 300s timeout before the background-process rerun.
- Live model pricing is fetchable from `https://openrouter.ai/api/v1/models` (free).

## 7. Where we are now / next steps

The detailing phase (option C) is COMPLETE:

- `docs/contract.md` rewritten to v2 (owner decisions, no re-ingestion, no free
  text, enforcement-not-construction). `docs/variant-isolation.md` drafted.
- `scripts/consultant.py` gained `--mode detail` (specify, not critique).
- Consultant detailing outputs: `scripts/consultant_out/detail_digest/` and
  `detail_threat/` (GPT-5.2 + Grok 4.7 each). Briefings: `detail_briefing_*.md`.
- Reconciled into `docs/digest-schema.md` (locked v2, amended band-only by P18/B3: 2-field cooldown-folded
  aggregate, 3-vector byte-equality allowlist, contract assertions) and
  `docs/threat-model.md` (assets S1-S9, sacrifice set, adversaries A1-A16,
  residuals R1-R14, out-of-scope O1-O10).
- `docs/leakfilter.md` schema section superseded (points to digest-schema.md);
  README stale parts fixed; `consultant_out/briefing.md` still current.

One item flagged in `docs/digest-schema.md` section 2: the stop-immediacy
exception (a stop emits ahead of the gate, safety over privacy). History:
confirmed in the P3 session, then REMOVED entirely by the owner's final R15
verdict (P18/B3) — a stop-driven close uses the ordinary gate, and no stop
information crosses the boundary; docs re-relocked.

Next steps, in order (per the consultants' shared recommendation):

0. **AI revision prompts are ready in `scripts/prompts/`** — self-contained,
   one change each, with a recovery checklist in `scripts/prompts/README.md`
   (read it first if context died). Run order: P1 → P2/P3 → P4; P5 after P1;
   P6 and B1 independent. B1 targets the main app repo and is strict-model-safe.
   STATUS: P1, P2, P3, P7 done (agent-run via crew.py builder rounds + local
   test verification; see the README checklist for integration notes P4/B1
   need). P3 panel-reviewed by GPT-5.2. P7 (fast covert cadence, owner
   decision 8) replaced the ISO-week gate — run order is now P4 → P5 → (P6)
   → B1.
   docs/digest-schema.md §2/§3 and docs/threat-model.md (R15) updated to the
   cooldown gate.
   This session's API spend: ~$0.077 (crew builder rounds $0.027 + GPT-5.2
   panel $0.050) — ledger total ~$0.767.
1. ~~Owner: confirm the stop-immediacy exception; sign off R1-R14~~ — DONE:
   ultimately superseded by the final R15 verdict (stop channel removed
   entirely, P18/B3).
2. Implement the JVM contract suite (digest schema assertions in
   `docs/digest-schema.md` section 6 + boundary rules in
   `docs/integration-test-plan.md`) — BEFORE `IntimacyBridge`.
3. Update `Contract.kt`: replace `OutboundDigest` with `DigestV2`.
4. Implement LeakFilter as the compiled equality allowlist (now three
   band-only vectors — P18).
5. Implement `IntimacyBridge` against the suite; UI wiring last.

---

## 8. Addendum — revision sessions (2025-12-15), supersedes section 7

### What was done

- **Phase A** (review + audits): 3-round consultant panel (GPT-5.2, R1, GLM,
  Kimi) + Grok red-team. 4 critical + 8 high findings. Full texts in
  `scripts/consultant_out/`, reconciliation in `docs/review-2025-12-15.md`.
- **Phase B** (plan + prompts): panel-planned, 3-consultant refined. Prompts
  live in `scripts/prompts/` with a per-prompt checklist in
  `scripts/prompts/README.md`.
- **Phase C** (execution): P8–P16 in the module, B2 in the main app. All done.
  Per-prompt summaries, review verdicts and rejections are in
  `docs/process-review-plan-build.md` (authoritative log).
- **Closure**: briefing for an independent re-check at
  `scripts/consultant_out/closure_briefing.md`; auditor verdict at
  `scripts/consultant_out/deepseek__deepseek-v4.1-flash-1214.md` (cost $0.0006).
  Verdict: fixes coherent and fail-closed; NEXT was a finding-by-finding closure
  matrix — already satisfied by the Closure map in `docs/review-2025-12-15.md`;
  remaining concerns map to the documented MEDIUM backlog (R16 concurrency,
  R17 diagnostics) and the R15 sign-off gate.

### Cost ledger addendum (after the ~$0.767 in section 6)

| Phase | Cost |
|---|---|
| A design + audits + Grok + plans + refine | ~$0.269 |
| C crew build/review calls P7–P16 (incl. null-content losses) | ~$0.150 |
| B2 (local + push, 0 model cost) | $0 |
| Closure auditor re-check (Flash-1214) | $0.0006 |
| **Session total** | **~$0.42** |
| **Grand total** | **~$1.19** of the $6.00 cumulative budget |

### Test state

- Module: `JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot" ./gradlew :module:test` — 111 green.
- Main app clone (`E:\Downloads\companion-2-main\companion-app-clone`): `./gradlew :core:test` — 134 green except 3 pre-existing `UpdateServerTest` failures (need `python3` on PATH; unrelated).
- B2 pushed to main-app main @ `71e0595` (on top of concurrent PR #7 / behaviour v9; re-verified green).

### Next steps

1. ~~Owner: sign off P16 / threat-model R15~~ — CLOSED 2025-12-15, then
   CORRECTED and IMPLEMENTED the same day. The owner's first reading ("module
   side is fine, moot") was revised: the stop bit must NEVER reach the main
   app ("let's not send this at all"). Implemented as P18 (module: band-only
   DigestV2, 3-vector LeakFilter, no stop bypass in the emit gate) and B3
   (main app: IntimacyBridge band-only byte-equality accept set, no stop
   accessor, retired stop vectors rejected), pushed @ `a335c23`. Docs
   (threat-model R15, digest-schema, prompts README) re-relocked to the
   band-only state; crew review round 18 APPROVED. No gates remain.
2. MEDIUM backlog (accepted, unscheduled): R16 concurrency (spend-cap check +
   persisted spend is not atomic — bounded one-reply overshoot assumes
   single-threaded; owner accepted, and added soft limits via P17), R17
   diagnostics posture (owner re-confirmed fine as-is, revisited at Android
   integration), turn() returning raw replies to in-process callers (owner
   accepted).
3. Main-app integration remains NOT started (same as before): contract suite,
   `DigestV2` in Contract.kt, LeakFilter as compiled allowlist, IntimacyBridge,
   UI wiring — order per section 7 items 2–5, all still valid.
4. Pre-existing: fix or quarantine the 3 `UpdateServerTest` failures upstream
   (PATH issue, not ours).

## Handoff addendum (2025-12-15, post-P18/B3): owner refinements for the NEXT session

State at handoff: P1-P18 and B1-B3 all done and verified; B3 on main-app main @
`a335c23`; module suite 116 green, main-app core 181 tests / 3 pre-existing
UpdateServerTest failures; crew review round 18 APPROVED; ledger ~$1.20 of
$6.00. No open gates from the previous scope. The items below are NEW owner
directions, not corrections to finished work.

1. **Owner intent correction — the band may be too strict.** Standing intent,
   restated by the owner: the main app MAY know that adult interactions were
   EMULATED (a coarse fact), but never explicit words or details. The current
   band-only digest (COLDER/UNCHANGED/WARMER) carries tone direction only and
   cannot express that fact. Next session should design (consultants) and, on
   the owner's pick, implement a minimal coarse "adult emulated" signal — a
   schema change, NOT a loosening of the leak rules: still no free text, no
   details, no timestamps, fixed alphabet, byte-equality allowlist.
2. **Timestamps (owner asked; answer for the record):** INTO the module, yes —
   `takenAt` ships with the snapshot and is accepted. OUT of the module, no —
   no digest or hint field carries a time; emission timing is owner-gated
   (cooldown + approval tap). Keep this asymmetry unless a consultant shows a
   strictly better option.
3. **crew.py reviewer reliability — fix early in the next session.** Symptom:
   deepseek-v4.1-flash-1214 returned null content on ~15KB review contexts in
   both recent review rounds (round 17: 1 wasted call; round 18: 2 wasted
   calls, ~$0.005 lost) — it spends the whole completion budget on hidden
   reasoning. The deepseek-chat fallback delivered both times. Fix options, in
   the order they should be tried: (a) swap REVIEWER to deepseek-chat with
   Flash as fallback; (b) escalate the reasoning cap ladder (2x then 4x) instead
   of one 2x retry; (c) chunk reviews over ~10KB into per-file passes. Verify
   with a real review call and record the result in the process doc.
4. **Budget utilization — owner directive: budgets are sized to be used.**
   Past rounds spent ~$1.20 of $6.00 partly by skipping consultant passes to
   save cents. Adjust the method: 3 consultants per design decision (distinct
   perspectives, allowed to disagree); one independent red-team pass per
   implementation that actively tries to prove the change leaks or breaks;
   proper crew review rounds; escalate paid retries rather than abandoning.
   Still not targets — but stop optimizing for under-spend.
5. **Kickoff prompt for the next session:** `scripts/prompts/next-session.md`
   (paste it as the first message).

## Session addendum (2025-12-15, post-P19/B4 design+implementation)

State: P19 (module) and B4 (main app) are IMPLEMENTED and REVIEWED. Schema v3
is the new locked outbound state: the digest carries `closeness_band` AND
`adult_emulation: NONE|EMULATED` (the owner's corrected intent: the main app
may know adult interactions were EMULATED, never words or details). Six
canonical vectors (71/75/74/78/71/75 bytes, lengths {71,74,75,78}); the three
band-only v2 vectors are RETIRED and rejected on both sides (coordinated
cutover). Module suite 128 green; bridge tests 21/21 green; core suite green
except the 3 pre-existing UpdateServerTest failures. Crew review round 19
APPROVED (deepseek-chat reviewer, first-call success — the item-A reviewer
fix is validated).

- Consultants: smarter tier hired per owner direction — GPT-6.2 Sol (LEAD,
  made the design pick with the agent concurring), Gemini 4 Hydrogen,
  Qwen4-Max (design panel), Kimi K3.1 Pro (red-team; verdict LEAKS/BREAKS ->
  adopted: 64-bit fold sum + regression test; documented residual R18 for the
  caller-asserted emulation marker). Briefings and outputs in
  `scripts/consultant_out/p19/`. `consultant.py` gained `--reasoning-tokens`.
- Docs re-locked to v3: digest-schema.md, threat-model.md (S6/R2/R15/sacrifice
  set/sign-off, new residual R18), prompts README (P19/B4 rows), process
  ledger.
- B4 push RESOLVED: after a policy block (child attempts denied twice), the
  owner authorized a main-direct retry and it SUCCEEDED — pushed to main-app
  main @ `62170d0` (IntimacyBridge.kt + IntimacyBridgeTest.kt, one commit).
  Clone synced to origin/main, tree clean. NO open items remain from this
  session.
- Session spend: ~$0.184 (A $0.0014, B $0.1354, C $0.0467). Grand total
  ~$1.38 of $6.00 — the smarter tier cost a fraction of the slack ($0.135 for
  four top-tier design calls) and the owner's budget-utilization directive
  was honored: 3-consultant design round, lead pick, red-team pass, crew
  review round all ran; nothing was skipped to save cents.
- crew.py reviewer: REVIEWER is now deepseek/deepseek-chat (Flash-1214
  fallback); null-content ladder escalates 2x then 4x. Verified on two real
  review contexts (16KB + 27KB) — both first-call successes, $0.0044 total.

## Session addendum (2025-12-15): Android integration WIRED (B5-B7)

The module now runs inside the main app. Bridge B4 reviewed and confirmed
consistent with the module side (six canonical v3 vectors byte-identical both
sides). Consultant wiring plan (1 call, GPT-6.2 Sol, $0.0135) in
`scripts/consultant_out/wiring/`. Implemented as crew builder rounds:

- Module vendored into the app clone at `vendor/companion2/module`; `:module`
  builds only with `-PwithApp=true`; app depends on it; `:core` never does.
- B5 `BridgeCompanionPort` (app .../privatechat/): the only app->module seam;
  snapshot parse fail-closed, digests re-verified against `LeakFilter.parse`
  before `applyDigestJson`. 8 tests green.
- B6 `PrivateStorage`/`ModuleKeystore`: per-variant encrypted files in
  `noBackupFilesDir`, one AndroidKeyStore key per variant, deleteVariant
  destroys the key (crypto-shred), corrupt/undecryptable state fails closed to
  empty, gate in its own namespace/key. 5 tests green. Manifest already had
  `allowBackup="false"`.
- B7 `PrivateRuntime` + screens: gate screen (single adult confirm), variant
  management (create, SEALED/DIGEST policy, delete-with-shred confirm), private
  chat (turns, exit with closeness step + adultEmulated), per-crossing approval
  dialog (CompletableDeferred + runBlocking, fail-closed default), outbound
  hint line (band/emulation only), module-owned OpenRouter key entry (separate
  KeyVault alias), system prompt from files-dir override or bundled asset.
  Wired via Root.kt/SettingsScreen.kt/CompanionApp.kt (lazy PrivateRuntime).
- Integration crew review: APPROVED round 1. All suites green; debug APK:
  `companion-app-clone/app/build/outputs/apk/debug/app-debug.apk`.
- Session spend ~$0.055 (ledger: docs/process-review-plan-build.md). Key moved
  to `.openrouter_key` outside both repos after the env key went stale.
- Remaining: owner on-device verification (install, gate, variant lifecycle,
  one digest crossing with approval tap); then optionally a DIGEST-variant
  end-to-end test and the R17 diagnostics revisit at real-device usage.

## Session addendum (2025-12-15): consultant-planned audits ran clean

One consultant (GPT-6.2 Sol, $0.037) audited the integration adversarially and
planned 5 targeted crew audits. Its 4 MUST-FIX findings were implemented (B8):
singleton store/gate instances, bridgeProvider so the enable toggle is read at
apply time, consent lifecycle (one live request, 5-minute timeout denies,
stale requests completed false, approve() only completes the current request),
chat-screen gate recheck. The audits (B9) then caught a REAL bug the crew fixed:
writes on a deleted variant recreated its file — now guarded by exists() checks
on every mutating store operation, with regression tests. All five audits closed
with quoted-line evidence (audit texts: scripts/crew_out/audit-*). Suites green,
APK rebuilt. Session spend ~$0.11; project total ~$1.55 of the $6.00 envelope.

## Session addendum (2026-12-16): one-way split — companion-2 is now the app

companion-app now shares the character ONE WAY (explicit-intent startActivityForResult to
`com.companion2.app.share.ReceiveCompanionActivity`, caller must be `com.companionapp` signed
with SHA-256 `89f2805f3fbc4e55ac7b1e08268fba0199cf705ea88ecdfd84316f4913558f33`) and has removed
its privatechat screens/runtime/storage, vendored module, digest and Import/Sync pull. Everything
the module did now lives here:

- `module/.../Intake.kt` (replaces ImportSync.kt): strict `SnapshotIntake` (256 KiB cap, strict
  JSON, unknown keys rejected, optional `schema_version` must be 1, optional `companion_id`),
  `CompanionIntake` (single-slot SEND/UPDATE → Stored/Duplicate/Rejected), `EntryStore`/
  `PluginEntry` (`updateSnapshot` now takes source), `StoredSnapshotPort`.
- Digest era retired: LeakFilter, OutboundBoundary, DigestV3/ClosenessBand/AdultEmulation,
  foldDigest, approver/cooldown, `CompanionPort.applyDigest`, variant outboundPolicy/cooldown,
  `SessionOutcome.policy`/`sentAt` removed. `ClosenessRating` (Colder/Same/Warmer) added; the
  rating is recorded on the outcome only — nothing leaves the app.
- `demo-app` is the real app: applicationId/namespace `com.companion2.app`, label "Companion 2",
  includes `:module` (projectDir ../module), release signingConfig reading
  `E:\Downloads\companion-2-main\secrets\companion2-release.properties` (keystore OUTSIDE both
  repos; release cert SHA-256 `e4892f52b3dffd00ffd7895fddd3dcea0d7308eb41f8e2cdc867ffaa4ee284d6`),
  `allowBackup=false`, `<queries package com.companionapp>`, exported ReceiveCompanionActivity
  (explicit intents only, no intent filter). New code under `com.companion2.app.*`:
  `share/ShareContract.kt`, `share/CallerVerifier.kt`, `share/ReceiveCompanionActivity.kt`,
  `privatechat/ModuleKeystore.kt` (vault codec + KeyVault), `privatechat/PrivateStorage.kt`
  (PrivateModuleStore/PrivateGateStorage/PrivateEntryStore), `privatechat/PrivateRuntime.kt`,
  `ui/Companion2Root.kt` + `ui/Screens.kt` (home, 18+ gate, variants, chat with Colder/Same/
  Warmer exit rating, settings: key/prompt/pinned model+caps), bundled
  `assets/companion2/session_system.txt`. Prototype `com.companion2.demo.*` files left in place,
  not wired into the launcher.
- Tests: module suite 9 suites / 89 tests green (`./gradlew :module:test`); app debug + signed
  release APK built (`demo-app/app/build/outputs/apk/release/app-release.apk`).
- Contract for companion-app: `docs/intake-contract.md`. Still to do on a device: SEND → OK,
  repeat SEND → DUPLICATE, UPDATE → OK, foreign caller/signature → REJECTED.

## Session addendum (2026-12-17): chat experience upgrade built with the crew (CHAT-00..11)

Detailed plan + planner outputs: `scripts/crew_out/chat-experience/` (consultant brief + 6 small
`crew.py plan` runs; big planner inputs length-stop because Flash reasoning eats the 3000 cap).
Prompts: `scripts/prompts/chat-*.md` with the checklist in `scripts/prompts/README.md`.
Built via `scripts/crew_out/chat/_build_runner.py` (prompt file -> crew.py build; `--max-tokens 32000`
needed for the big Screens.kt rounds). Module: 115 tests green; app: `testDebugUnitTest` green +
`assembleDebug` green.

What changed (bridge untouched: Intake.kt / CompanionPort.kt / Contract.kt / share/* / manifest /
docs/intake-contract.md / session_system.txt wording):
- Pinned model fixed to a real OpenRouter id (`deepseek/deepseek-chat`) + guard test.
- Real multi-turn: `ChatMessage(role, content)`; `turn()` sends a rolling window (24 turns / 6000 chars)
  as user/assistant messages; user+companion turns recorded only after a successful reply.
- `SessionManager`: `ensureGreeting` (kv `greeting`, generated once, cached, fail-soft),
  `regenerate`, `editUserTurn`, `deleteTurn`, `deleteSession`, `clearUnknownCost`, `monthSpendUsd`,
  per-variant generation settings (`gen.temperature` 0.0..1.5, `gen.maxTokens` 100..1600),
  bounded `{{history}}`, private memory (`summarizeSession` -> kv `privateMemory` cap 8, rendered
  under the existing `{{memories}}` block under "From your private conversations:").
- `ModuleStore` (+InMemory +app PrivateModuleStore): `editTurn`, `deleteTurn`, `deleteSession`
  (removes session+turns+session-scoped spend kv; outcomes untouched).
- App: `assets/companion2/memory_summary.txt` + PrivateRuntime prompt pack serving;
  ChatScreen bubbles/timestamps/auto-scroll/typing/Copy/Edit/Delete/Regenerate + greeting + post-exit
  summary + spend banner/hard-cap disable + human error mapping + clear-unknown-cost action;
  sessions list screen (title from first user turn, date, Open/Ended, delete confirm, New chat via
  rating dialog) + read-only transcript; CharacterCardScreen (read-only snapshot card).
- New module tests: ChatActionsTest (12), PrivateMemoryTest (9), plus SessionTest/ModelClientTest/
  ModelPolicyTest additions.
- Out of scope (unchanged): streaming replies, swipe alternative stacks, yes/no user personas.
