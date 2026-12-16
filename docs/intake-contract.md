# Intake contract — one-way snapshot sharing (Companion 2)

This is the wire contract between the companion app (`com.companionapp`) and this app
(`com.companion2.app`). It replaces the old in-process bridge + digest design. The split is
strictly one-way: companion-app shares the character when the owner taps Send/Update; this
app never reads from companion-app, never pulls or schedules, and sends nothing back beyond
the result of the receive call.

## Facts to hardcode on the companion-app side

| | |
|---|---|
| Receiving app package | `com.companion2.app` |
| Receiving activity (FQCN) | `com.companion2.app.share.ReceiveCompanionActivity` |
| Release signing certificate SHA-256 | `e4892f52b3dffd00ffd7895fddd3dcea0d7308eb41f8e2cdc867ffaa4ee284d6` |
| Intent | explicit (`setClassName("com.companion2.app", "com.companion2.app.share.ReceiveCompanionActivity")`), started with `startActivityForResult` |

The activity is exported with **no intent filter** — only explicit intents reach it.

## Caller checks on this side (all before any extra is read)

1. `getCallingPackage()` must be non-null and equal `com.companionapp` (it is null for plain
   `startActivity` launches, which are rejected).
2. On API 31+, the launched-from UID must map to that package.
3. The package's current signer (`GET_SIGNING_CERTIFICATES`; `GET_SIGNATURES` pre-28) must
   have SHA-256 `89f2805f3fbc4e55ac7b1e08268fba0199cf705ea88ecdfd84316f4913558f33`.
   Any mismatch sends nothing.

`<queries><package android:name="com.companionapp"/></queries>` is declared so the signing
certificate can be read on API 30+.

The pin is the exact current signer; if companion-app ever rotates its signing key, the
constant in `ShareContract.kt` must be updated with a new release of this app.

## Request (companion-app → this app)

Extras on the explicit intent:

| Extra | Value |
|---|---|
| `com.companion2.extra.MODE` | `"SEND"` or `"UPDATE"` |
| `com.companion2.extra.SNAPSHOT_JSON` | the exact `IntimacyBridge.snapshotJson` string (unchanged payload) |

`SEND` is the first share; `UPDATE` is sent only after the owner confirms, to replace the
stored copy.

## Result (this app → companion-app)

| Case | `resultCode` | `com.companion2.extra.RESULT` | `com.companion2.extra.REASON` |
|---|---|---|---|
| Stored | `Activity.RESULT_OK` (−1) | `"OK"` | — |
| Already stored (SEND) | `1` | `"DUPLICATE"` | short hint to use Update |
| Rejected | `0` (`RESULT_CANCELED`) | `"REJECTED"` | short reason |

An unanswered or crashed call also arrives as `RESULT_CANCELED`, so it can never be
mistaken for OK.

Decision matrix (one stored companion slot):

| Mode | Copy stored? | Outcome |
|---|---|---|
| SEND | no | store → OK |
| SEND | yes | DUPLICATE (nothing changes) |
| UPDATE | yes | replace snapshot-derived fields only → OK |
| UPDATE | no | store → OK |
| any | invalid caller / payload | REJECTED + short reason |

An UPDATE never touches this app's private data: variants, chats, ratings and the key stay
as they are; only the shared character snapshot is replaced.

## Payload schema

Unchanged from `IntimacyBridge.Snapshot` (`companion-app`: `core/.../IntimacyBridge.kt`):

```
{
  "persona": { name, userName, relationship, stage, personality, values, interests, voiceNotes },
  "relationship": { warmth, trust, stage, notes },
  "memories": [ { text, kind, importance, createdAt } ],          // max 40
  "recentTranscript": [ { role: "user"|"companion", text, at } ], // max 20
  "takenAt": <millis>
}
```

Requested additive fields (both optional; the receiver works with or without them):

- **`schema_version`** (int, currently `1`) — recommended once added: lets the receiver fail
  closed on future shapes instead of misparsing. If present it must be `1`; if absent it is
  treated as `1`. Any other value → `REJECTED "unsupported schema version"`.
- **`companion_id`** (string, `[A-Za-z0-9._:-]{1,128}`) — recommended: a stable opaque id of
  the character (e.g. its row id), so Update can rename the persona without looking like a
  different companion. Used as the stored entry's source key; absent → source `"companion"`.

Unknown fields are rejected (`REJECTED "invalid snapshot schema"`).

## Validation limits (untrusted input, checked before storing)

- Payload ≤ 256 KiB UTF-8; strict JSON only (no leniency, unknown keys fail).
- `memories` ≤ 40 lines; each: non-blank text ≤ 2048 chars, `kind` ≤ 128, `importance` 0–10,
  `createdAt` 0..2100-01-01.
- `recentTranscript` ≤ 20 lines; `role` ∈ {`user`,`companion`}, text ≤ 8192 chars, `at`
  0..2100-01-01.
- `persona.name` non-blank ≤ 256; `userName` ≤ 256; `relationship` ≤ 128; `stage` ≤ 64;
  `personality`/`values`/`interests` ≤ 4096; `voiceNotes` ≤ 8192.
- `relationship.warmth`, `trust` 0–100; `stage` ≤ 64; `notes` ≤ 4096.
- `takenAt` 0..2100-01-01.

Rejection reasons are short strings such as `"empty payload"`, `"payload too large"`,
`"invalid snapshot schema"`, `"unsupported schema version"`, `"invalid companion id"`,
`"invalid persona name"`, `"persona field too long"`, `"invalid relationship"`,
`"too many memories"`, `"invalid memory line"`, `"too many transcript lines"`,
`"invalid transcript line"`, `"invalid takenAt"`, `"not started for result"`,
`"caller not trusted"`, `"caller mismatch"`, `"caller unsigned"`,
`"signature mismatch"`, `"unknown mode"`, `"missing snapshot"`.

## Storage and privacy on this side

- Snapshot + variants/sessions/turns/ratings: encrypted files in `noBackupFilesDir`, one
  AndroidKeyStore AES/GCM key per namespace/variant; `allowBackup=false`; deleting a variant
  destroys its key (crypto-shred).
- The receive path performs no network I/O and does not consult the 18+ gate; the gate
  governs opening a private session and every model call.
- No exported service, provider or receiver exists in this app. The activity result above is
  the only thing that ever comes back.

## Snapshot payload size note

Keep the payload comfortably below the binder transaction limit; the receiver rejects
anything over 256 KiB. The normal 40-memory / 20-line snapshot is a few KiB.
