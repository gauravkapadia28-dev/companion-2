# Session kickoff — band enrichment (P19/B4) + process fixes

You are continuing the companion-2 work. Read first, in this order:

1. `HANDOFF.md` — full history; note the "Handoff addendum (2025-12-15,
   post-P18/B3)" section at the bottom. It contains the owner corrections this
   session must honor.
2. `docs/process-review-plan-build.md` — the ledger and method lessons.
3. `docs/digest-schema.md` and `docs/threat-model.md` — the currently locked
   band-only outbound state.
4. `scripts/prompts/README.md` — the prompt-checklist pattern you must keep.

## Work items, in this order

**A. Process fix (small, first).** `scripts/crew.py` reviewer reliability:
deepseek-v4.1-flash-1214 returned null content on ~15KB review contexts in both
recent review rounds — it burns its whole completion budget on hidden reasoning,
wasting paid calls. Try, in order: (a) make deepseek-chat the primary REVIEWER
with Flash as fallback; (b) escalate the reasoning cap ladder (2x then 4x
instead of one 2x retry); (c) chunk reviews over ~10KB into per-file passes.
Verify with one real review call, record what worked in the process doc.

**B. Design (consultants, ~3 with distinct perspectives).** Design the minimal
coarse "adult emulated" signal per the owner's corrected intent: the main app
may know that adult interactions were EMULATED, never the explicit words or
details. Consultants should weigh at least: (1) a second small enum field in
the digest (e.g. `mature: NONE|EMULATED`), (2) widening the existing band
enum, (3) a separate one-slot channel with its own cooldown. Constraints,
unchanged: no free text, no details, no timestamps outbound, fixed alphabet,
byte-equality allowlist, entropy accounting (schema doc section 7) updated for
whatever is added. Deliverable: a comparison table plus a recommendation.
**The owner picks before any implementation.**

**C. Implement the owner's pick** as P19 (module side: Contract, LeakFilter,
Session fold, tests) and B4 (main-app side: canonical set, Slot, hint accessor,
tests), following the P18/B3 pattern from the ledger: agent-direct
implementation, docs re-lock, then a full crew review round.

**D. Docs re-lock.** digest-schema (new vectors, byte sizes, section 7),
threat-model (S6 and the R-table), prompts README (P19/B4 rows), process
ledger, HANDOFF.md.

## Method and budget (owner directive)

Budgets exist to be used, not hoarded. Previous sessions spent ~$1.20 of $6.00
partly by skipping consultant passes to save cents. This session: use the
consultant passes, use the red-team pass, escalate paid retries instead of
abandoning them. Suggested allocation: A ~$0.1, B ~$0.7, C review ~$0.3,
D ~$0.1, remainder is slack for retries — not targets, do not pad, report
spend honestly.

## Standing rules (unchanged)

- After every step, update the process doc ledger and the prompts README.
- CRLF files: normalize, edit, restore. Module repo is not a git repository.
- Main-app pushes go through the GitHub connector `push_files`; git push from
  the clone is denied, and the connector's `get_file_contents` is broken for
  that repo (malformed blob SHA) — do not rely on it.
- `JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot"
  ./gradlew :module:test` from the module root; `./gradlew :core:test` from
  the main-app clone.
