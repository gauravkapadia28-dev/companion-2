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
└──────────────────────┘  digest only  │   ├─ DeepSeekClient           │
       ▲                               │   └─ OutboundBoundary         │
       │ never written to              └──────────────────────────────┘
```

- **Reads are one-shot.** A session opens by taking a `SessionSnapshot` through the port (persona,
  relationship state, chosen memories, a capped transcript tail). Nothing reads the companion again
  until the next session opens. Shapes and rules: [docs/contract.md](docs/contract.md).
- **Writes are bounded.** The default outbound policy is `SEALED`: the companion is told nothing.
  `DIGEST` allows a metadata digest only, whose summary must pass `LeakFilter`, a compiled-code
  filter in the spirit of the app's `SafetyFloor` that no configuration can weaken.
- **Storage is separate.** Session turns live only in the module's `ModuleStore`. The companion
  app's SQLite store never sees them.
- **The gate.** No session opens until the user has confirmed twice, a day apart, that they are an
  adult; the unlock lapses after thirty days. The confirmations live in the module's own store.
- **Prompts are not shipped here.** The module carries no prompt text: `PromptPack` loads
  `session_system.txt` from wherever the app configures it, and refuses to run without it. The
  private voice belongs to whoever configures the module, not to this repository.
- **Its own model and key.** Calls go straight to DeepSeek with a module-owned key and a module-owned
  spend record; the companion app's OpenRouter key, cap and cost log are untouched.

## Building

`./gradlew :module:test` runs without an Android SDK. CI runs it on every push (see
`.github/workflows/test.yml`).

## The app-side bridge

The companion repo gains one file, `core/src/main/kotlin/com/companionapp/core/IntimacyBridge.kt`,
which implements the port from its own types (`CharacterCard`, `Memory`, `Store`) and applies a
digest only as the contract allows. The wiring is one-way by construction: the bridge hands over a
frozen snapshot and accepts a digest; nothing else crosses.
