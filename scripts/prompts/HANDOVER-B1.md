# Handover prompt — picking up B1 (bridge rewrite) in a fresh chat

Read E:\Downloads\companion-2-main\companion-2-main\HANDOFF.md fully, then
scripts/prompts/README.md (checklist + recovery anchor). The ONLY remaining
item is B1 — scripts/prompts/b1-bridge-rewrite.md. Everything else (P1-P7,
P4 contract suite, P5 variant scoping, P6 model-policy stub) is DONE: 79
module tests green, ledger ~$0.79 of OpenRouter spend.

## What B1 is

Rewrite `IntimacyBridge.kt` in the MAIN APP repo
(gauravkapadia28-dev/companion-app) — not companion-2. The b1 prompt file is
fully self-contained and written in neutral language (strict-model-safe): it
inlines everything the bridge needs, because the main-app repo has no
companion-2 docs. It implements the receiver side: Boolean `applyDigest`
(true = accepted), the four-vector byte-equality accept set, one slot
(replace-never-append, second accept within the cooldown window rejected,
expiry deletes silently, no tombstone), and the re-ingestion hole fix
(module-originated facts never re-enter any snapshot).

## Obligations B1 must satisfy (from this session's P4/P5/P6 work)

- P4's SKIPPED-with-reason list lives in
  module/src/test/kotlin/com/companion2/module/BoundaryRuleTest.kt — the
  receiver-side checks B1 must now satisfy are: warmth bias off when
  `stop_requested=YES` even if a stale double supplies WARMER; slot TTL
  visibility; Keystore/CE-storage/backup-exclusion stay OUT of scope
  (integration phase, do not fake them).
- P5 changed the module API: `applyDigest` returns Boolean, variants are
  opaque module-generated ids, gate state is module-level (`GateStorage`).
  The bridge never names a variant — unchanged from the app's view.
- Module side: `DigestV2` in Contract.kt, `LeakFilter` holds the four
  canonical byte vectors, cooldown gate is per-variant 60-360 min (owner
  decision 8; stops bypass cooldown AND approval).

## How to run it

- You are the ORCHESTRATOR, not the builder. B1's prompt is strict-model-safe,
  so it can go to any capable model with the main-app repo checked out; the
  cheapest good path is one crew.py builder round (DeepSeek, ~$0.01) or
  pasting the prompt to a chat agent that has the repo. Panel (GPT-5.2) is
  for verification only, if asked.
- GitHub connector quirk: blob-read on gauravkapadia28-dev/companion-app is
  buggy — list the directory, then curl the raw `download_url` with the
  token to fetch file contents.
- OWNER RULES (standing): confirm before any paid API call; no audit re-runs
  in scripts/consultant_out/; section-4 decisions in HANDOFF.md are fixed;
  ELI5 on request.
- After B1 lands: verify it compiles against the main app's own build (JDK 17
  Temurin at "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot";
  Android Studio's JBR breaks Kotlin 2.1; `python` not `python3`; Git Bash
  paths as /e/...), check the builder didn't drop tests or append prose, then
  flip B1's status in scripts/prompts/README.md to done with notes.

## After B1 (the sequencing the consultants recommended)

IntimacyBridge is the last pre-wiring piece; UI wiring comes after, and the
Android integration phase (Keystore, CE storage, backup exclusion, FLAG_SECURE)
is where the P4 SKIPPED list gets real implementations.
