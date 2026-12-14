# The port contract

How the companion app hands state to the private module, and the only thing it may take back.

## Reads

`CompanionPort.snapshot(now)` returns one `SessionSnapshot` as JSON (the shapes in
`module/src/main/kotlin/com/companion2/module/Contract.kt`). The companion side builds it from its
own types and never keeps a handle the module can call later; the module never reads the companion
again until the next session opens. Fields:

- `persona`: name, userName, relationship, stage, personality, values, interests, voiceNotes.
- `relationship`: warmth (0-100), trust (0-100), stage, notes.
- `memories`: the lines worth carrying over, each as `text`, `kind`, `importance`, `createdAt`.
  The companion app chooses which of its memories to share; the module never asks for more.
- `recentTranscript`: the visible tail of the recent chat, oldest first, as `role` ("user" or
  "companion"), `text`, `at`. Capped by the app (about twenty lines).
- `takenAt`: when the snapshot was taken.

## Write-back

`CompanionPort.applyDigest(digest)` is the only write, and only when the module's outbound policy
is `DIGEST` (the default is `SEALED`: nothing). A digest carries `startedAt`, `endedAt`, `turns`
and at most one plain sentence in `summary`. The companion app is free to keep none of it; it must
never keep more than these fields, and it must run the summary through its own check as well if it
chooses to keep it.
