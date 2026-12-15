# Variant isolation spec

Status: draft by the agent (owner option C), synthesizing the Grok 4.7 and
GPT-5.2 round-3 audits. Not implemented yet. Companion documents:
`docs/contract.md` (port), `docs/leakfilter.md` (outbound filter),
`docs/integration-test-plan.md` (proof).

## The adversary, in one line

Not the module's own code going wrong — the *environment*: another variant's
session, the main app's process, a device backup, a forensic image, logcat, a
crash report, or a digest coming back through the front door. Isolation has to
hold against all of them, because the module runs in the main app's process and
same-process "one-way" is a convention, not a wall.

## Variant entity

Each variant is a first-class record in ModuleStore:

- `variantId` — opaque, module-generated, never derived from the label.
- `label` — optional owner-facing name. Module-only. Never crosses the port,
  never enters a digest, never appears in a main-app tombstone (no record that
  names the variant survives deletion outside the module).
- `outboundPolicy` — `SEALED` | `DIGEST` | `NONE`. Default `SEALED`.
- `createdAt`, `lastUsedAt` — module-only.

The active variant is chosen inside the module's UI. The bridge never names a
variant; it takes a snapshot and returns at most one digest, and the module
decides, from the active variant's policy, whether anything crosses at all.

## Scoping rule

**Every** piece of variant data is bound to a variant id: session rows, turns,
module memories, prompt overrides, policy records, request metadata, spend-log
entries. Concretely:

- Repositories take `variantId` on every call. No unscoped read or write exists
  in the API surface — "all variants" queries are not offered, not even
  internally.
- In-memory clients (ModelClient buffers, PromptPack caches, session state) are
  per session, never process-global. A shared buffer or cache is a
  cross-variant leak by construction.
- A session that has not bound a variant id cannot open.

Contract-suite tests cover id mix-up (open variant A, ensure no row of variant B
is reachable through A's repositories) and concurrent variants.

## Storage and keying

- Module data lives in **credential-encrypted** storage, not device-encrypted:
  unavailable before first unlock, gone from a device-locked extraction.
- **Per-variant content key.** Each variant's data is encrypted under a random
  256-bit key; that key is wrapped by a module key held in the Android Keystore.
  Reading a variant requires unwrapping its key; destroying the wrapped key is
  the delete (below).
- The module's OpenRouter key is Keystore-backed, never logged, never written to
  app preferences or plain files.
- **Backup and transfer exclusion.** The module directory is excluded from
  Android Auto Backup and device transfer (`fullBackupContent`/`dataExtractionRules`
  in the app manifest — the app side must cooperate; this is a documented
  requirement on the bridge host, tested at integration).
- **No session text in ambient surfaces.** Notifications, recents/thumbnails,
  logcat, and crash payloads never carry session content, variant labels, or
  prompt text. Crash reporting for the module's process scope is off or fully
  redacted.

## Deletion — crypto-shred

Deleting a variant means all of:

1. destroy the variant's wrapped key in Keystore — the content becomes
   unrecoverable even where ciphertext remains;
2. delete the variant's namespace: rows, files, SQLite WAL/shm sidecars, caches,
   pending (not-yet-applied) digests;
3. the label and metadata rows are deleted too; what survives is at most
   ciphertext-shaped residue with no key.

Applied digests already merged into the main app **cannot be recalled**; the
contract and the delete-confirmation UI say so plainly. Rotation of the module
Keystore key re-wraps live variants' keys; it never silently orphans one.

## Digest re-ingestion (the hole that got us here)

A DIGEST variant's output must not become another variant's input:

- digests are stored in the main app only as the accepted struct, and the
  snapshot builder excludes them by construction (contract rule: no
  module-originated facts in any snapshot);
- module-side, digests are never written into module memory or any row a
  session reads;
- contract test: apply digest → take snapshot → assert absence; store a digest
  module-side → open any variant → assert the digest content is unreachable.

## Boundary enforcement (in-process reality)

Same-process isolation is enforced, not assumed:

- Build-time dependency rule (ArchUnit/Konsist): module source must not import
  the main app's database, Keystore, OpenRouter client, or app-only types; the
  module's Gradle dependency set contains nothing app-side.
- The JVM contract suite (`docs/integration-test-plan.md`) proves behavior:
  unscoped reads fail, SEALED/NONE emit zero bytes, rejected digests write
  nothing, gate lapses are clock-safe.
- The bridge is one file and stays one file; widening `SessionSnapshot` or the
  digest struct is a contract change requiring an owner decision and a failing
  test first.

## Model policy (module-owned access)

- OpenRouter-only, module-owned key and spend log (per-variant spend entries are
  metadata bound by the scoping rule; they never cross the port).
- v1: one pinned vetted model; rotation machinery built, auto-rotation off.
  Weekly refresh (cheapest above the quality threshold) is a manual report until
  switched on by owner decision.
- Allowlist/blocklist with a documented adult-content ToS review per provider;
  "unrestricted" means "on the allowlist", never "the model says uncensored".
- Zero-data-retention preferred, verified per provider at each refresh; a
  refresh may not silently move traffic to a provider whose ZDR claim failed.
- Fallback chain with a defined order; per-session cost ceiling; monthly budget
  cap that fails closed (no session) rather than overrunning.
- Model calls fail closed on auth/timeout errors and never retry into a
  non-allowlisted host.
