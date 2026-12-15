# The port contract (v2)

How the companion app hands state to the private module, and the only thing it may
take back. This version matches the owner decisions of record (HANDOFF section 4)
and the round-3 audit findings; it supersedes v1 and the `OutboundDigest` shape
currently in `Contract.kt`.

The bridge is not wired yet. Per `docs/integration-test-plan.md`, the JVM contract
suite is written before `IntimacyBridge`, and the bridge is implemented against it.

## Parties, and why trust is not one of them

Three parties run in one app process:

- the **main app**, owning the companion (`CharacterCard`, `Memory`, `Store`),
  its OpenRouter key, and its cost log;
- **`IntimacyBridge`** (one file, in the main app), which implements the port from
  the main app's types;
- the **module** (this repo), owning the gate, variants, sessions, its own store,
  and its own OpenRouter key.

The boundary is one-way by *enforcement*, not by construction: code in one process
can technically read anything. Containment is proven two ways, both required:

1. a build-time dependency rule (ArchUnit/Konsist): module source must not import
   the main app's storage, keys, OpenRouter client, or app-only types;
2. the JVM contract suite in `docs/integration-test-plan.md`.

The adversary model and the accepted residual risks live in
`docs/threat-model.md`; accepting them is an owner sign-off, not an
implementation detail.

## Variants

A **variant** is an alternate private persona of the one companion. Variants live
only in the module. The main app never sees variant ids, labels, policies, counts,
or last-used times — the port carries no variant identity in either direction.

- Exactly one companion exists, inherited from the main app. The module never
  creates, lists or manages characters.
- Each variant has its own session data, its own memories, its own prompt
  overrides, and its own outbound policy: `SEALED`, `DIGEST`, or `NONE`.
- `SEALED` and `NONE` are indistinguishable at the port: both mean zero bytes
  cross. The distinction is product-level only (a `SEALED` variant's UI may still
  offer the digest option later; `NONE` never will).
- Isolation rules between variants: `docs/variant-isolation.md`.

## Reads

`CompanionPort.snapshot(now)` returns one `SessionSnapshot` as JSON (the shapes in
`module/src/main/kotlin/com/companion2/module/Contract.kt`). The companion side
builds it from its own types and never keeps a handle the module can call later;
the module never reads the companion again until the next session opens. Fields:

- `persona`: name, userName, relationship, stage, personality, values, interests,
  voiceNotes.
- `relationship`: warmth (0-100), trust (0-100), stage, notes.
- `memories`: the lines worth carrying over, each as `text`, `kind`, `importance`,
  `createdAt`. The companion app chooses which of its memories to share; the
  module never asks for more.
- `recentTranscript`: the visible tail of the recent chat, oldest first, as `role`
  ("user" or "companion"), `text`, `at`. Capped by the app (about twenty lines).
- `takenAt`: when the snapshot was taken.

Read rules:

- **No module-originated facts.** A digest (below) applied into the main app must
  never re-enter any snapshot — not through `relationship.notes`, not through
  `memories`, not through the transcript. Digests are not memories. This is what
  keeps a `SEALED` variant sealed against a `DIGEST` sibling. Proven by a contract
  test: apply a digest, take a snapshot, assert no digest field appears anywhere.
- The port is read exactly once per session open; later app-side mutations are
  invisible to the session.
- A closed or lapsed gate never reaches the snapshot provider at all.
- The snapshot carries no keys, no file paths, no full history.

## Write-back

`CompanionPort.applyDigest(digest)` is the only write, and only when the active
variant's policy is `DIGEST`. Under `SEALED` or `NONE` the bridge receives nothing
at all — there is no empty-digest call.

The digest is a **typed struct with no free text, ever.** The v1 shape
(`startedAt`, `endedAt`, `turns`, `summary: String`) is superseded: exact
timestamps and the free-text summary are both out. (That historical v1 list
describes the original prototype struct; the authoritative "never carry" list —
turn counts, duration buckets, day-of-week, deltas, flags — lives in
`docs/digest-schema.md` section 2's reject list. The two lists are consistent:
v1's fields are a subset of what the reject list bans, stated at the struct
level.) The v2 field set is locked in
`docs/digest-schema.md`; its headline constraints:

- exactly three fields — `schema_version`, `closeness_band` (COLDER /
  UNCHANGED / WARMER), `stop_requested` (NO / YES) — all aggregates over the
  unsent DIGEST-policy backlog since the last accept, never per-session records;
- emission is a **cooldown gate** (owner decision 7): per-variant cooldown of
  60–360 minutes (default 360), every crossing additionally requires the
  per-crossing approval tap, an explicit user stop bypasses both, and the
  first-ever exit skips the cooldown but is still a crossing that requires
  approval (see `docs/digest-schema.md` section 3);
- acceptance is byte-equality against four canonical strings (≤72 bytes); no
  string field exists that a model or prompt could fill with content;
- the payload must pass **LeakFilter** (`docs/leakfilter.md`), a compiled-code
  allowlist no configuration can weaken; a rejected digest writes nothing,
  including when the receiver throws mid-write;
- the main app keeps at most the one accepted struct — replace, never append,
  no accept log, no timestamps — must ignore unknown fields, and must not
  derive memories, notes, or relationship changes from it (the band projects
  only into a live, expiring continuity hint).

Presence is content. The digest may tell the companion that private sessions
happen — at cooldown-window granularity (60–360 min, default 360), only while an
accepted slot is unexpired — and carry one tone sign and one consent bit; that is
the owner's choice and it is the *whole* channel. Everything descriptive stays
in the module. The quantitative bound for the cooldown cadence is derived in
`docs/digest-schema.md` section 7; because accumulation over many windows per
day differs from the old weekly analysis, that section carries an explicit
owner sign-off flag (P16).

## The gate

- One adult confirmation unlocks private mode; the unlock lapses after 30 days
  (owner decision: kept).
- The gate lives in the module's own store. `Clock` is injected so tests can move
  time forward and backward; backward jumps never unlock.
- No session opens — and therefore no snapshot is taken — while the gate is
  closed or lapsed.

## Model access

- **OpenRouter-only, never vendor-direct.** The module owns its OpenRouter key
  and its spend record; the main app's key, cap and cost log are untouched.
  Keystore-backed key storage is an Android-integration-phase requirement; until
  then the key is supplied by the host configuration and never logged.
- v1 pins **one** vetted model. No auto-rotation. What exists today is a weekly
  refresh *report* (fetch + parse + manual review, rotation explicitly off);
  automatic cheapest-above-threshold switching is future work, not dormant
  machinery.
- "Unrestricted" is defined by a provider/model allowlist with a documented
  adult-content ToS review, not by a model's marketing. Zero-data-retention
  providers are preferred; **ZDR verification is a TODO** — claims are to be
  checked per provider, per refresh, and that check is not implemented yet.
- A fallback chain is a **TODO** (not built). The per-session cost ceiling and
  monthly budget cap are enforced (fail-closed); a failed model call fails the
  session, it never degrades into sending private content to a non-allowlisted
  host.

## Deletion

Deleting a variant destroys its data by **crypto-shred**: per-variant content is
encrypted under a key wrapped by a Keystore key; destroying the Keystore-wrapped
key is the delete. Row deletes are not deletion (SQLite WAL/freelist, backups).
Full rules: `docs/variant-isolation.md`.

Applied digests already merged into the main app cannot be recalled by the
module; the contract states this plainly rather than pretending otherwise.

## What the port never carries

In either direction: variant identities, module memory contents, session turns,
prompt text, keys, file paths, or anything free-text. If a future change needs
one of these, it is a contract change, decided by the owner, not a field added.
