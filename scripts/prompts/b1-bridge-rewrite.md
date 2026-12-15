# B1 — Rewrite IntimacyBridge: structured digest with a cooldown slot, no memory writes

Repo: companion-app (gauravkapadia28-dev/companion-app). One file:
`core/src/main/kotlin/com/companionapp/core/IntimacyBridge.kt`, plus its tests.
This file implements the read-only door to the separate privacy-mode module.
Everything needed is inline; do not browse other docs.

## Why

The current bridge applies an incoming digest by writing its summary into the
memory store (`store.addMemory`, `KIND_SHARED`). That memory then flows back
into every future snapshot via `snapshotJson` — private-mode facts re-entering
the snapshot is exactly what the port contract forbids. The digest format is
also changing from a free-text summary to a tiny fixed structure.

## The new digest format (complete spec — nothing else is valid)

The module hands back at most one digest, a JSON object with exactly three
fields, all required:

- `schema_version`: integer, must be `2`
- `closeness_band`: one of `COLDER`, `UNCHANGED`, `WARMER`
- `stop_requested`: one of `NO`, `YES`

Acceptance is **byte-equality against exactly these four canonical strings**
(fixed key order, no whitespace, UTF-8, no BOM):

1. `{"schema_version":2,"closeness_band":"COLDER","stop_requested":"NO"}` (68 bytes)
2. `{"schema_version":2,"closeness_band":"UNCHANGED","stop_requested":"NO"}` (71 bytes)
3. `{"schema_version":2,"closeness_band":"WARMER","stop_requested":"NO"}` (68 bytes)
4. `{"schema_version":2,"closeness_band":"UNCHANGED","stop_requested":"YES"}` (72 bytes)

Anything else — any other field, any missing field, any other value, different
key order, extra whitespace, numbers as strings, length not in {68, 71, 72} —
is **rejected and dropped entirely**: nothing written, nothing logged, no
exception message containing the payload. A legal-length payload that is not
one of the four strings is also rejected. There is no lenient parsing of any kind.

## Required changes

1. Replace the nested `Digest` data class with a `DigestV2` equivalent of the
   three fields above (keep it `@Serializable` if you like, but acceptance must
   be the byte-equality check, not lenient decoding).
2. **`applyDigestJson` returns `Boolean`** (true = accepted and stored, false =
   dropped) and must never call `store.addMemory` or write to memories,
   transcript, or relationship state — for any outcome. False covers every
   drop: digests switched off, invalid payload, cooldown reject, anything.
   Instead:
   - keep at most ONE accepted digest slot in the bridge's own persistence
     (a small table/file in the bridge's namespace, not the memory store):
     new accept replaces the old, never appends; no accept log, no row of
     history, no auto timestamps in the persisted record beyond the hidden
     expiry time;
   - take one new constructor parameter `cooldownMinutes: Int = 360`,
     appended after the existing parameters (existing parameters keep their
     order and meaning); clamp it to the range 60..360;
   - the slot carries a hidden expiry = accept time + cooldownMinutes (in
     milliseconds against the injected `Clock` — the bridge already takes
     one). The expiry is not a digest field and nothing companion-visible
     exposes it;
   - reject a second accept while the slot is unexpired (inside the cooldown
     window): the new digest is dropped entirely and the existing slot is
     unchanged;
   - the slot expires silently at its hidden expiry: expiry deletes it with
     no tombstone, no "cleared" event, nothing observable. Once expiry has
     been observed the slot is gone for good — a backward clock jump never
     resurrects it.
3. **Projection**: expose the accepted slot only as a live hint — two enums
   (`closenessBand`, `stopRequested`) present while the slot is unexpired.
   The hint goes to live UI controls only. It must NOT reach: `snapshotJson`,
   the memory store, the transcript, `MemoryKeeper`, or any persisted
   relationship state. When `stop_requested` is `YES`, warmth influence is
   off: the hint may still carry `UNCHANGED`, but no consumer may read a
   warmth direction from a stopped slot (the four legal vectors never combine
   `YES` with `WARMER`, so a stopped slot carries no warmth signal at all).
4. `snapshotJson` stays byte-identical in behavior for a given app state —
   in particular it must be unchanged by a digest apply. Add a test proving
   snapshot bytes before apply equal snapshot bytes after apply.
5. `LeakCheck` no longer runs on the digest path (there is no free text to
   check). Leave the `LeakCheck` object in place if other code uses it; if
   nothing else uses it, delete it.
6. Keep: the constructor shape (`store`, `clock`, `settings`, `writeDigests`,
   `memoryLines`, `transcriptLines`), `snapshotJson` content, and `enabled()`.
   `writeDigests = false` still means nothing is accepted or stored.
   Do not migrate or touch pre-existing `KIND_SHARED` memory rows — out of scope.

## Tests (JVM, injected clock, no emulator)

Keep the existing non-digest tests in IntimacyBridgeTest.kt (snapshot shape,
capping, enabled-off); replace the four v1 digest tests with this set:

- Each of the four strings accepted (`applyDigestJson` returns true); each
  rejected case above drops with zero persisted change (store, slot, memories
  all byte-identical to pre-call) and returns false.
- Receiver exception mid-apply equals a reject.
- Two accepts inside one cooldown window: second rejected (false), first slot
  unchanged.
- Expiry after the cooldown clears silently; backward clock jumps never
  resurrect or emit anything (an expired slot stays gone).
- Hint present iff slot unexpired; only two enum properties; a stopped slot
  exposes no warmth influence.
- Snapshot-bytes-unchanged after apply (the re-ingestion regression test).

## Definition of done

The module's Gradle tests pass on the JVM. `applyDigestJson` returns Boolean.
`grep -n addMemory` in IntimacyBridge.kt returns nothing on the digest path.
