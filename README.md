# Companion 2 — the private companion app

The private, adult mode for the companion app (`gauravkapadia28-dev/companion-app`), now a
standalone app of its own (`com.companion2.app`). The split is strictly ONE-WAY:

```
companion app (com.companionapp)              companion-2 (this repo / com.companion2.app)
┌──────────────────────────┐  user taps Send   ┌────────────────────────────────────────────┐
│ IntimacyBridge           │  / Update         │ ReceiveCompanionActivity                   │
│  snapshotJson (payload)  │ ────────────────▶ │  ├─ caller + pinned-cert check             │
│  (persona, relationship, │  explicit intent  │  ├─ strict SnapshotIntake (size/schema)    │
│   40 memories, 20 lines) │  startActivity-   │  └─ CompanionIntake → encrypted EntryStore │
└──────────────────────────┘   ForResult       │ StoredSnapshotPort → SessionManager        │
        ▲                                       │  ├─ AdultGate (18+, 30-day lapse)          │
        │ only an activity result               │  ├─ PromptPack (bundled/override prompt)   │
        │ (OK / DUPLICATE / REJECTED)           │  ├─ OpenRouterClient (own key, own caps)   │
        │ — no digest, no pull, no service      │  └─ PrivateModuleStore (variants, chats)   │
┌──────────────────────────┐                    └────────────────────────────────────────────┘
│ NOTHING else comes back  │
└──────────────────────────┘
```

What lives here now (everything the old in-process module + privatechat integration did):

- **Receive path.** One exported activity, explicit intents only. Rejects any caller that is
  not `com.companionapp` signed with the pinned SHA-256. Payload is untrusted input: byte cap,
  strict JSON, field bounds. Returns OK / DUPLICATE / REJECTED(reason); an Update replaces the
  stored snapshot-derived fields only. Full contract: [docs/intake-contract.md](docs/intake-contract.md).
- **Private chat + screens** (`demo-app/`, Compose): home, 18+ gate, variants, private chat
  with the exit **Colder / Same / Warmer** rating, settings (OpenRouter key, system prompt,
  pinned model + spend caps).
- **Variants.** Alternate private personas of the one shared companion; each has its own
  encrypted sessions, turns, ratings. Delete = crypto-shred (per-variant AndroidKeyStore keys,
  encrypted files in `noBackupFilesDir`, `allowBackup=false`).
- **Its own model and key.** OpenRouter only, app-owned Keystore-backed key, pinned model
  (`ModelPolicy.DEFAULT`), per-session and monthly spend caps enforced by `SessionManager`.
- **One-way by construction.** The outbound digest machinery (LeakFilter, OutboundBoundary,
  DigestV3, cooldown/approval, `CompanionPort.applyDigest`) and the Import/Sync pull path were
  removed; the module has no outbound channel type at all (pinned by `BoundaryRuleTest`).

## Layout

- `module/` — pure-JVM engine (no Android imports, enforced by ArchUnit): `SnapshotIntake` +
  `CompanionIntake` + `EntryStore` (`Intake.kt`), `SessionManager`, `AdultGate`, `ModuleStore`,
  `OpenRouterClient`, `ModelPolicy`, `PromptPack`, `StoredSnapshotPort`.
- `demo-app/` — the Android app (`com.companion2.app`), its own Gradle build; includes `:module`
  via `projectDir = ../module`. New code lives under `com.companion2.app.*`
  (`share/ReceiveCompanionActivity.kt`, `privatechat/PrivateRuntime.kt`, `privatechat/PrivateStorage.kt`,
  `privatechat/ModuleKeystore.kt`, `ui/Screens.kt`). The old prototype screens under
  `com.companion2.demo.*` are kept in place (owner decision) but are not part of the app flow.

## Building and testing

- Module tests (no Android SDK needed; CI runs this on every push):
  `./gradlew :module:test` — 9 suites / 89 tests.
- App build: `cd demo-app && ./gradlew :app:assembleDebug :app:assembleRelease` (JDK 17).
- Release signing: keystore and `companion2-release.properties` live OUTSIDE both repos at
  `E:\Downloads\companion-2-main\secrets\`; the Gradle build reads them from there and skips
  release signing when absent. Release certificate SHA-256:
  `e4892f52b3dffd00ffd7895fddd3dcea0d7308eb41f8e2cdc867ffaa4ee284d6`.

## Historical docs

`docs/contract.md`, `docs/digest-schema.md`, `docs/leakfilter.md`, `docs/variant-isolation.md`,
`docs/threat-model.md` and `docs/integration-test-plan.md` describe the retired in-process
bridge + digest design and are kept for history. The current contract is
[docs/intake-contract.md](docs/intake-contract.md).

