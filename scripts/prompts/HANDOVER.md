# Handover prompt — companion-2 detailing/revision phase

Read E:\Downloads\companion-2-main\companion-2-main\HANDOFF.md fully before
doing anything — it is the complete project state (decisions, environment,
audit findings, cost ledger, where we stopped). Then read
scripts/prompts/README.md — the checklist and recovery anchor. Follow its
first unchecked item.

## Context in one line

companion-2 is a private adult-mode companion module for a personal companion
chat app. The consultant audit rounds and the detailing phase are DONE
(docs/digest-schema.md locked v2, docs/threat-model.md with residuals
R1-R15). We are now executing AI revision prompts (P1-P7, B1) that implement
the locked specs.

## Your role

You are the ORCHESTRATOR, not the builder. You do not write feature code
yourself except small mechanical fixes (imports, visibility, test-harness
repairs) while integrating. The division of labor:

- BUILDING: the crew in scripts/crew.py (DeepSeek builder) — run
  `python scripts/crew.py build "<instruction>" --file <prompt.md> --file <sources...> --out crew_out/<name> --round N --max-tokens 16000`
  then integrate its output from crew_out/ into the repo.
- VERIFYING: you run `JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot" ./gradlew :module:test`
  locally (free) and fix compile errors; write precise review-notes files and
  run builder rounds again if the draft misses the prompt.
- PANEL/CONSULTANTS: scripts/consultant.py sends a briefing to a stronger
  model (openai/gpt-5.2 was ~$0.04-0.05 per call; watch output truncation,
  re-ask to continue if cut). Use the panel for spec verification of finished
  work and for detailing new prompts — not for routine builds.
- Trust your own judgment on integration; the builder drafts are rough.

## Owner rules (standing)

1. Do NOT re-run any audit in scripts/consultant_out/.
2. Owner decisions in HANDOFF.md section 4 are fixed unless the owner says
   otherwise — especially decision 8: per-conversation digest cooldown
   60-360 min, per-crossing approval, stops bypass both, no timestamps.
3. Confirm before any paid OpenRouter API call; the owner checks the ledger
   (currently ~$0.77 spent of a $0.5 budget — over knowingly).
4. Question assumptions; ELI5 when the owner asks.

## Status and order (details in scripts/prompts/README.md checklist)

DONE: P1 (DigestV2 contract), P2 (LeakFilter), P3 (fold/gate/lifecycle),
P7 (fast covert cadence — cooldown gate + approval). 51 tests green.

REMAINING, in this order:

1. P4 — p4-contract-suite.md: JVM contract suite over the FINAL rules
   (P2+P3+P7). Read the P7 row of the README checklist first.
2. P5 — p5-variant-scoping.md: per-variant scoping in ModuleStore; migrates
   P7's kv settings into variant records.
3. P6 — p6-model-policy.md: stub; gets detailed (panel) when the owner
   expands the customization panel (JanitorAI-style realism settings).
4. B1 — b1-bridge-rewrite.md: main app repo (github connector:
   gauravkapadia28-dev/companion-app; blob-read is buggy — list dir, then
   curl the raw download_url with the token). Needs the owner's explicit go.
   Implements the Boolean applyDigest + removes the re-ingestion hole.

## Environment quirks

- Windows Git Bash: absolute paths as /e/Downloads/companion-2-main/companion-2-main;
  `python` (not python3); OPENROUTER_API_KEY is in the user env.
- Kotlin 2.1 fails on Android Studio's JBR — always use the JDK 17 Temurin
  JAVA_HOME above.
- The builder sometimes rewrites whole test files and drops existing tests,
  or emits prose after the last class — check both before integrating.
- Demo-app prototype files: leave in place (owner decision).
