# Companion 2 — the private module

A separate module for the companion app (`gauravkapadia28-dev/companion-app`) that holds a private,
adult mode with the same companion. It is built and maintained independently of the companion app's
own pipeline, and it is the only place where this mode's content lives.

## What connects to what

```
companion app                          companion-2 (this repo)
┌──────────────────────┐    read       ┌──────────────────────────────┐
│ IntimacyBridge       │──────────────▶│ CompanionPort → SessionManager│
│ (CharacterCard,      │               │   ├─ AdultGate                │
│  Memory, Store)      │◀──────────────│   ├─ PromptPack (user files) │
└──────────────────────┘  digest only  │   ├─ ModelClient (OpenRouter)│
       ▲                               │   └─ OutboundBoundary        │
       │ never written to              └──────────────────────────────┘
```

- **Variants.** The module manages alternate private personas ("variants") of
  the one companion inherited from the main app. Each variant has its own
  session data, its own memories, and its own outbound policy: `SEALED`
  (nothing crosses), `DIGEST` (the digest, nothing else), or `NONE`. The main
  app never sees variant ids, labels, or policies. Isolation rules:
  [docs/variant-isolation.md](docs/variant-isolation.md).
- **Reads are one-shot.** A session opens by taking a `SessionSnapshot` through the port (persona,
  relationship state, chosen memories, a capped transcript tail). Nothing reads the companion again
  until the next session opens. Shapes and rules: [docs/contract.md](docs/contract.md).
- **Writes are bounded.** The default outbound policy is `SEALED`: the companion is told nothing.
  `DIGEST` allows one structured digest per ISO week (week-folded, no free text, no timestamps,
  accepted only as one of four canonical byte strings) validated by `LeakFilter`, a compiled-code
  allowlist that no configuration can weaken. Schema:
  [docs/digest-schema.md](docs/digest-schema.md). Filter: [docs/leakfilter.md](docs/leakfilter.md).
- **Storage is separate.** Session turns live only in the module's `ModuleStore`, per variant,
  credential-encrypted, with per-variant Keystore-wrapped keys; deleting a variant is a
  crypto-shred. The companion app's SQLite store never sees them.
- **The gate.** No session opens until the user has confirmed once that they are an adult; the
  unlock lapses after thirty days. The confirmations live in the module's own store. The gate is
  an intent gate, not a security control (see [docs/threat-model.md](docs/threat-model.md)).
- **Prompts are not shipped here.** The module carries no prompt text: `PromptPack` loads
  `session_system.txt` from wherever the app configures it, and refuses to run without it. The
  private voice belongs to whoever configures the module, not to this repository.
- **Its own model and key.** Calls go through OpenRouter only — never vendor-direct — with a
  module-owned Keystore-backed key and spend record; the companion app's key, cap and cost log are
  untouched. v1 pins one vetted model; auto-rotation is built but off.

## Building

`./gradlew :module:test` runs without an Android SDK. CI runs it on every push (see
`.github/workflows/test.yml`).

## The app-side bridge

The companion repo gains one file, `core/src/main/kotlin/com/companionapp/core/IntimacyBridge.kt`,
which implements the port from its own types (`CharacterCard`, `Memory`, `Store`) and applies a
digest only as the contract allows. The wiring is one-way by *enforcement* — a build-time
dependency rule plus the JVM contract suite prove it, since the module runs in the same process:
the bridge hands over a frozen snapshot and accepts at most one digest; nothing else crosses.
