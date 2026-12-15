# Digest schema v3 (locked; P19/B4, 2025-12-15)

Status: locked. Produced by the detailing phase (owner option C): drafted from
the round-3 audit constraints, then specified by GPT-5.2 and Grok 4.7
(`scripts/consultant_out/detail_digest/`) and reconciled by the agent. The
reconciliation choices are logged at the bottom.

**Amendment 2025-12-15 (P18/B3):** the owner's final R15 verdict removed the
stop channel entirely. A stop-driven close emits via the ordinary gate or not
at all; no stop information crosses.

**Amendment 2025-12-15 (P19/B4, this document):** the owner's corrected intent
— the main app MAY know that adult interactions were EMULATED (a coarse fact),
never the explicit words or details — is implemented as a **required second
enum** `adult_emulation: NONE | EMULATED` beside the untouched band. Schema
version 3. The accept set is six canonical vectors; the three band-only v2
vectors are retired non-canonical bytes (coordinated cutover, no dual
acceptance). Designed by a three-consultant round (GPT-6.2 Sol lead, Gemini 4
Hydrogen, Qwen4-Max) with the pick made by the lead; red-teamed by Kimi K3.1
Pro (`scripts/consultant_out/p19/`).

Governing invariant (unchanged from `docs/leakfilter.md`): **no user-provided or
model-generated free text ever leaves the module** — and no counting, timing, or
combinatorial channel either. Presence is content; the schema is designed so
that the retained digest is the *whole* observable.

## 1. The struct

The digest is a cooldown-window aggregate with exactly three fields (all unsent
DIGEST outcomes since the last accepted apply fold into one struct). It is not a
per-session record.

| Field | Type | Allowed values |
|---|---|---|
| `schema_version` | int | `3` only |
| `closeness_band` | enum | `COLDER`, `UNCHANGED`, `WARMER` |
| `adult_emulation` | enum | `NONE`, `EMULATED` |

- All fields required, exactly one value each, no optional fields.
- All fields are **aggregates over the unsent DIGEST-policy backlog** since the
  last accepted apply. No per-session field exists.
- The port returns 0 or 1 digests — never a list, never an "empty" struct.

Legal combinations — a closed set of six (band x emulation, all pairs legal):

| schema_version | closeness_band | adult_emulation |
|---|---|---|
| 3 | COLDER | NONE |
| 3 | COLDER | EMULATED |
| 3 | UNCHANGED | NONE |
| 3 | UNCHANGED | EMULATED |
| 3 | WARMER | NONE |
| 3 | WARMER | EMULATED |

(Retired note: the original v2 added a `stop_requested` field with a four-vector
closed set and a "stop discards tone" dominance rule. The owner's R15 verdict
removed it; see §7.)

## 2. Sender fold (module-side, not a field)

- Backlog = unsent session outcomes with outbound policy `DIGEST`, since the
  last accepted apply. `SEALED` and `NONE` outcomes are ignored entirely — they
  cannot cause emission and do not change the bytes.
- Empty `DIGEST` backlog → return empty (a no-op, not a tombstone).
- Every backlog outcome — including a stop-driven close — folds **by its
  closeness steps like any other**: the band is `sign(sum(closeness_step))` —
  negative → `COLDER`, zero → `UNCHANGED`, positive → `WARMER`. **Magnitude is
  discarded.** The sum is computed in 64-bit space: an Int wrap must never flip
  the band's sign (red-team hardening, P19 session). A stop is module-internal
  state (`SessionOutcome.stop`); it does not override the band and is not
  represented on the wire.
- **Emulation fold (P19):** `adult_emulation` is the OR of the per-session
  execution markers over the same backlog: `EMULATED` iff at least one unsent
  DIGEST outcome latched `adultEmulated`, else `NONE`. The marker is latched
  ONLY when adult interactions were actually emulated during that session —
  never on a request, a mode selection, or a textual assertion. Like
  `closenessStep` and `stop`, it is a module-internal, caller-asserted fact:
  the enforcement boundary is the module's own UI, not the `exit` signature
  (accepted residual, see threat model). The marker changes neither the band,
  the gate, nor eligibility; it clears at the accepted apply exactly as the
  band's inputs do (it is a backlog-window status, not a lifetime status).
- Emission is gated only by the ordinary emit gate (§3) — there is no
  stop-specific bypass, immediacy path, or dominance rule. Emission remains
  **unconditional** on any non-empty DIGEST backlog that passes the gate —
  including the all-neutral `(3, UNCHANGED, NONE)`. Conditional
  "only when something happened" emission stays rejected: it would make a
  digest's existence mean "something notable happened", turning presence itself
  into a signal.

## 3. Timing and retention

| Rule | Specification |
|---|---|
| No time field | Timing side channels are closed by deferral and folding, never by bucketing a timestamp into the struct. |
| Emit gate | At a session close: unsent DIGEST backlog non-empty AND at least the variant's cooldown (60–360 min, default 360) since the last accept AND the owner approved this crossing. No exceptions — the retired stop bypass is gone. |
| Multi-window fold | The whole unsent backlog (since the last accept) folds into one digest; window count is not a field. |
| Accept | Clears the backlog. Receiver keeps at most **one** slot — replace, never append. |
| Reject | Backlog kept; the sender retries the same canonical struct only (never rewrites into a different legal vector to probe). |
| Slot expiry | Hidden `slot_expires_at` = accept time + the variant's cooldown. Not a digest field; not readable from the live hint, memories, transcript, logs, or snapshot. Expiry deletes the slot silently — no tombstone, no "cleared" event. |
| Second accept within one cooldown window | Rejected; existing slot unchanged. |
| Relationship state | **Not modified by accept.** The band is not a summand; two WARMER windows leave WARMER, never "+2". |

Emit cadence (owner decision, P7 session — supersedes the ISO-week deferral):
the gate is **per conversation (variant)**. A digest may cross at a session
close when (a) the unsent DIGEST backlog is non-empty, (b) at least the
variant's cooldown has passed since the last accepted digest — a per-variant
setting in minutes, **clamped 60–360, default 360** — and (c) the owner taps an
explicit **per-crossing approval** in the module. A refused approval keeps the
backlog silently; the next close retries. The fold window is "everything unsent
since the last accept"; the window count is never a field. References to
"weekly" elsewhere in the docs mean the default 360-minute cadence. The timing
channel this opens (digest existence reveals an approved send) is accepted
deliberately by the owner: realism over timing privacy.

The only companion-visible projection is a live continuity hint carrying
exactly `closeness_band` and `adult_emulation` (P19), present only while the
slot is unexpired, passed as control enums — never interpolated into stored
text, never fed to the memory summarizer, the transcript, or `SessionSnapshot`
construction.

## 4. Wire form and the equality allowlist

Serialized form is UTF-8 JSON, fixed key order, no whitespace, no BOM. The
LeakFilter accepts a serialized digest **iff it is byte-identical to one of the
six canonical strings** (byte counts verified programmatically):

1. `{"schema_version":3,"closeness_band":"COLDER","adult_emulation":"NONE"}` — 71 bytes
2. `{"schema_version":3,"closeness_band":"COLDER","adult_emulation":"EMULATED"}` — 75 bytes
3. `{"schema_version":3,"closeness_band":"UNCHANGED","adult_emulation":"NONE"}` — 74 bytes
4. `{"schema_version":3,"closeness_band":"UNCHANGED","adult_emulation":"EMULATED"}` — 78 bytes
5. `{"schema_version":3,"closeness_band":"WARMER","adult_emulation":"NONE"}` — 71 bytes
6. `{"schema_version":3,"closeness_band":"WARMER","adult_emulation":"EMULATED"}` — 75 bytes

Legal lengths are exactly {71, 74, 75, 78}; the cap is 78 because that is the
longest legal vector, not because slack is allowed. The allowlist is compiled
into the module, has **no registration API**, and no configuration, reflection,
or prompt content can add a field, token, or byte to it. In-process, the value
must be exactly the final `DigestV3` type — not null, not a subclass, not a
Map, not a JSON tree. Because the six vectors are the only legal shapes,
byte-equality alone is a full validation; `validate()` on an in-process digest
checks only that `schemaVersion == 3`.

## 5. Rejection rules

Fail closed. No coercion, no defaulting, no partial field copy.

- UTF-8, no BOM, no whitespace outside the six vectors; duplicate keys, missing
  keys, extra keys, and any key order other than the canonical one are rejected.
- `schema_version` must be the integer token `3` — not `"3"`, `3.0`, `03`, `1`,
  `2`, `4`, `0`, or `-1`.
- Enums are exact uppercase tokens; wrong case, homoglyphs, and unknown
  constants fail. Null is rejected and must never become `UNCHANGED`, `NONE`,
  or `3`.
- **The retired band-only v2 vectors (`{"schema_version":2,...}`) are just
  non-canonical payloads** — rejected like any other bytes, never coerced to a
  v3 value, never accepted (coordinated cutover, no dual acceptance). The same
  applies to the retired four-field stop vectors and to every v1 field name
  (`turn_count`, `duration_bucket`, `day_of_week`, `closeness_delta`,
  `asked_to_stop`, `flags`). A v1 or v2 payload that also carries v3 fields is
  rejected entirely — no best-effort extract.
- Free text, variant ids, policy names, timestamps, window/digest ids, nested
  objects, arrays, noise bits: all rejected.
- On any rejection: drop entirely; write nothing — slot, memories, transcript,
  relationship state, snapshot inputs, counters, error records, tombstones.
  The previous slot, if any, is unchanged. A receiver exception mid-apply rolls
  back to the pre-call state. **The rejected payload is never logged or
  persisted** — it may be an attempted leak — and the companion-visible context
  gets no error string.

## 6. Contract-suite assertions (JVM)

Merge of the GPT-5.2 and Grok 4.7 assertion lists (full texts in
`scripts/consultant_out/detail_digest/`), as amended by P18 (band-only) and
P19 (v3, six vectors): the suite implements these against the v3 accept set.

Schema acceptance/rejection:

1. Each of the six canonical strings is accepted and round-trips to the
   matching (band, emulation) pair; each has its exact byte length
   (71, 75, 74, 78, 71, 75).
2. Rejected with state unchanged: unknown key; missing key; wrong type
   (`v:"3"`, enums as ints); invalid enum string (case variants, homoglyphs);
   null; oversized or non-canonical bytes (inserted space, BOM, key reorder,
   padding, length not in {71,74,75,78}); nested object or array; duplicate
   keys; the retired four-field stop vectors; **and the three retired band-only
   v2 vectors** (accepted-by-nobody; they leave no slot behind).
3. A subclass, Map, or JSON tree carrying the three legal values is rejected.
4. v1 and v2 payloads are rejected and none of their values appear in receiver
   state.
5. `DigestV3` is final and exposes exactly the three components; a reflective
   or config attempt to add a field or token (e.g. `stop_requested`,
   `duration_bucket`) leaves the six-vector accept set unchanged.

Receiver atomicity and retention:

6. A rejected digest leaves persistent and in-memory state byte-for-byte
   unchanged; no "last accepted digest" update; rejection bytes in no log.
7. A receiver exception mid-apply equals a reject (same non-writing invariants).
8. After accept, retained slot count is exactly 1; a second valid band accept
   inside the same cooldown window (before slot expiry) is rejected and the
   first slot is unchanged.
9. No history, list, or accept log is created or appended; no auto-added
   timestamp column appears; no companion-visible counter changes.
10. Advancing the clock past `slot_expires_at` clears the slot, writes no
    tombstone, and leaves the snapshot equal to the pre-apply snapshot. No
    companion-visible object exposes `slot_expires_at` or any accept time.

Fold semantics:

11. Cooldown-window cadence: a session close before the variant's cooldown has
    elapsed publishes nothing; the first close after cooldown expiry (with the
    per-crossing approval granted) publishes at most one digest; the unsent
    backlog from several elapsed windows folds into that one digest.
12. Internal steps `+2, +2, -1` fold to `WARMER`; `+2, -2` folds to
    `UNCHANGED`; five `+2` sessions and one `+1` session produce
    byte-identical digests (magnitude discarded); `Int.MAX_VALUE` and `+1`
    fold to `WARMER` (no Int wrap flips the band).
12b. Emulation fold (P19): one backlog outcome with the execution marker set
    folds to `EMULATED`; all-unmarked folds to `NONE`; a marked SEALED or
    already-sent outcome never sets the flag; the marker never changes the
    band or the emit gate.
13. A stop-driven close folds **by its closeness steps like any other outcome**
    — no dominance rule, no special vector, no bypass of the emit gate.
14. A neutral DIGEST session still emits `UNCHANGED`/`NONE`; an empty or
    SEALED/NONE-only backlog yields an empty return and no slot write.
15. Extra SEALED sessions and a second variant id do not change the digest
    bytes; none of the six vectors contain a variant id, policy name, count,
    or digit other than the version `3`.

Re-ingestion and projection:

16. After an accept, the next `SessionSnapshot` contains none of the digest
    field names or enum tokens, and snapshot bytes equal the pre-apply bytes.
17. Snapshot construction takes neither `DigestV3` nor the live hint as a
    parameter or component (architecture rule, checked by reflection/build).
18. The live hint exposes only `closeness_band` and `adult_emulation` (P19),
    exists only while the slot is occupied, and vanishes at expiry.
19. Memory summarizer input never contains the hint object or digest bytes;
    persisted relationship state, memories, and transcript equal pre-apply
    copies after accept.

## 7. Recombination proof (information accounting)

> **OWNER VERDICT (2025-12-15, revised twice, final; IMPLEMENTED by P18/B3):
> the stop channel does not exist across the boundary.** The digest is
> band-only; `stopRequested` is module-internal state; a stop-driven close
> emits only via the ordinary gate (cooldown + approval + normal fold) or not
> at all. The retired two-channel accounting below is kept for the record.

### 7.1 Per-window observable (amended: one channel, seven states)

One channel leaves the slot:

- **Digest channel** (cooldown- AND approval-gated): a window contains either
  no emission, or one emission from the six v3 vectors (3 bands x 2 emulation
  states). The per-window observation alphabet is
  {empty} x {COLDER, UNCHANGED, WARMER} x {NONE, EMULATED} → 7 states →
  **log2(7) ≈ 2.807 bits per window** (up from log2(4) = 2 in the band-only
  v2 state).

(Retired: the stop channel — bypassing cooldown and approval, ≤1 bit per
stop-driven close — was removed by owner verdict; with it goes the log2(5) ≈
2.32-bit instantaneous joint slot bound, which becomes **log2(4) = 2 bits**
for the band-only slot.)

### 7.2 Accumulation at the shipped cadence

The receiver-side slot holds at most log2(7) ≈ 2.807 bits at any instant
(depth 1, TTL-bounded, replace-never-append), but a watcher keeping an external
log accumulates one independent sample per observation. The window is
owner-adjustable 60–360 min (default 360):

| Channel | Gate | Max observations/day | Accumulation ceiling |
|---|---|---|---|
| Digest, weekly (retired) | week gate | ~0.14 | ≤ **0.39 bits/day** (2.807 bits/window) |
| Digest, 360 min (default) | cooldown + approval tap | 4 | ≤ **11.23 bits/day** |
| Digest, 60 min (owner minimum) | cooldown + approval tap | 24 | ≤ **67.38 bits/day** |

Digest-channel ceilings are damped by, in order of strength:

1. **The approval tap** — every emission requires a human "yes" per
   crossing (P8 made the default fail-closed `{ false }`). A watcher cannot
   get samples the owner does not actively approve; the owner's tapping rate
   is the true rate limit, and each tap is visible to the owner as such.
2. **The slot's replace-never-append + TTL** — receiver-side state never
   exceeds the 2.807-bit instantaneous bound; nothing persists past the TTL.
3. **Byte-identical re-transmission** — a re-emitted identical struct carries
   zero new information; only vector changes inform.

(Retired: the stop-channel row of the old table — its removal is the owner's
2025-12-15 verdict, and no replacement stop-shaped channel was added.)

### 7.3 What is and is not recoverable

A patient watcher with a full external log of the live hint can, over time,
recover a coarse timeline of closeness direction changes AND of whether any
adult emulation happened in approved windows (up to one digest observation per
approved window). They still cannot infer: session count (stop-free sessions
emit nothing), turn count, duration, time of day, variant count or identity,
policy names, transcript content, escalation trajectory, the explicit words or
details of any interaction, **whether or when the user stopped**, or anything
about SEALED/NONE sessions. The wire format carries zero timing, content, or
count — and zero stop information. `NONE` refers only to the outcomes included
in the folded backlog; it is a window status, not a lifetime attestation.

### 7.4 Plain statement of the residual

At the default 360-minute cadence the digest channel leaks up to ~11.23
bits/day, gated by the owner's own approval taps; at the 60-minute minimum up
to ~67.38 bits/day — if an owner approves every crossing at minimum cadence for
weeks, the accumulated coarse timeline (tone direction + emulation windows) is
a real loss of timeline privacy, not a rounding error. **The stop channel is
gone entirely (owner verdict, implemented P18/B3).** The emulation fact is
carried by design and at the owner's corrected intent (P19); its marker is
caller-asserted module-internally (same trust level as `closenessStep`), and
the receiver cannot distinguish a marked from an unmarked fold beyond what the
coarse enum states. If even the instantaneous 2.807-bit slot state must not
leak, the owner's control is the variant policy `SEALED` — v3 deliberately adds
no quieter payload.

## 8. Reconciliation log

Historical record of the detailing-session debate. The cadence decisions below
("folded weekly", "waits for the weekly fold") were superseded by the P7
cooldown cadence (60–360 min, default 360, per-crossing approval) and the
2025-12-15 audit's fail-closed approval rule. The stop-related rows were
superseded by the owner's final R15 verdict (P18/B3): the stop field, its
dominance rule, its immediacy bypass, and its approval bypass are all retired.
The fold, byte-equality, and receiver-effect decisions are unchanged.

| Question | GPT-5.2 | Grok 4.7 | Adopted |
|---|---|---|---|
| Field set | `v`, `rapport_shift`, `boundary_event` | `schema_version`, `closeness_band`, `stop_requested` | Grok's naming, then **amended band-only** — `stop_requested` retired by owner verdict |
| Emission | Conditional: only on threshold crossing, ≥72h min interval, 0-48h jitter | Unconditional on non-empty DIGEST backlog, folded weekly | Grok's weekly fold — conditional emission makes presence itself a signal; the week gate already caps frequency and de-correlates timing |
| Stop urgency | Safety bypasses rate limit, emits immediately | Stop waits for the weekly fold | **Retired** — the stop channel no longer crosses; a stop-driven close uses the ordinary gate |
| Acceptance test | Structural validation + ≤256 byte cap | Byte-equality against 4 canonical strings | Grok's — strictly stronger; no encoding channel survives (now 3 canonical strings) |
| Receiver effect | Relationship meter may nudge, capped at one step per digest | Accept modifies nothing; live hint only, TTL-bounded | Grok's — zero accumulation beats capped accumulation |
| Excluded from v1 draft | All six v1 fields, with reasons | Same, with reasons | Agreed — both keep only tone-sign and consent |
| Assumed bits | ≤2 bits per digest, saturation rule | ≤2.32 bits total, depth-1 slot | Grok's accounting is the tighter bound; band-only the slot bound is log2(4) = 2 bits |
| Emulation fact (P19) | — (pre-v3 round) | — (pre-v3 round) | Second required enum `adult_emulation: NONE\|EMULATED` (GPT-6.2 Sol lead pick, option A, over widening the band enum or a second channel); OR-fold of per-session execution markers; six vectors; coordinated cutover. Red-team (Kimi K3.1 Pro) hardening adopted: 64-bit fold sum; marker trust level documented |
