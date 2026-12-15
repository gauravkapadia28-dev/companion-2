# Threat model

Status: locked. Produced by the detailing phase (owner option C): specified by
GPT-5.2 and Grok 4.7 (`scripts/consultant_out/detail_threat/`), reconciled by
the agent. Reconciliation choices are logged at the bottom. Sign-off line:
**accepting this model means accepting residuals R1-R14 and R16-R18 plus the
sacrifice set in section 3 — nothing else leaks without a new owner decision.
R15 owner verdict (2025-12-15, revised twice, final): the stop channel must NOT
cross into the main app at all — `stopRequested` is module-internal and a
stop-driven close emits nothing stop-related across the boundary. IMPLEMENTED:
P18 on the module side and B3 on the main-app side (stop-channel removal), then
P19 on the module side and B4 on the main-app side (digest v3: a required
second enum `adult_emulation: NONE | EMULATED` beside the untouched
closeness_band — six canonical vectors, the three band-only v2 vectors retired
and rejected). Owner's corrected intent (P19): the main app MAY know that
adult interactions were EMULATED — a coarse fact — never the words or details;
the v3 design pick was delegated to the consultant lead (GPT-6.2 Sol) per
owner direction, from the three-consultant round (GPT-6.2 Sol lead / Gemini 4
Hydrogen / Qwen4-Max), red-teamed by Kimi K3.1 Pro. Crew review round 18
(P18+B3): APPROVED (see docs/process-review-plan-build.md).**

Same-process reality is FIXED: the module runs in the main app's process, so
isolation is contractual (build rules + tests), not a wall. Everything below is
written against that fact.

## 1. Assets, ranked

Rank = harm of unwanted disclosure to a person the owner did not mean to tell.

| ID | Asset | Why sensitive | Sacrificed by the wide digest? |
|---|---|---|---|
| S1 | Session turns (user + model text, streaming buffers, regenerations) | Highest personal harm; direct explicit content | No |
| S2 | Module memories (facts, summaries, embeddings) | Long-term; correlates sessions; deanonymizes | No |
| S3 | Runtime prompts (system assembly, history packing) | Reveal adult framing; reconstruct behavior | No |
| S4 | Variant labels and display names | "Adult mode" as a name *is* the fact of adult activity | No |
| S5 | The fact of adult activity (occurred, which variant, when, how often) | Owner: sensitive even absent content | **Yes — the accepted exposure** |
| S6 | Digest field values | Non-recallable once applied | **Yes — exactly the fields `docs/digest-schema.md` v3 lists, no others** (closeness_band + adult_emulation) |
| S7 | Pending (not-yet-applied) digest | Pre-sacrifice copy | No — lives only in the module tree |
| S8 | Spend/timing records | Reveal usage patterns | Partially: provider-side metadata exists |
| S9 | Shipped code (templates, class names, manifest) | Not a confidentiality target | No |

Keys: per-variant content key (K1), Keystore wrapping key (K2, non-exportable),
module OpenRouter key (K3), wrapped key blob (K4). None is sacrificed by the
digest; K1-K4 never appear in a digest, log, URL, or header.

## 2. What privacy means here (and what it does not)

Privacy is exactly these three claims, nothing stronger:

1. **Content-confidential** — S1-S4 exist as plaintext only in module UI during
   a session and as ciphertext at rest (credential-encrypted storage, per-
   variant keys wrapped by Keystore); they cross the process boundary only on
   the provider request path.
2. **Activity-minimized** — S5 is written to no log, notification, recents
   entry, crash payload, analytics event, clipboard, backup, or main-app
   persistence — except the accepted DIGEST apply path and provider metadata.
3. **Key-confined** — K1/K2 never leave the device; K2 is hardware-backed and
   non-exportable; K3 never touches disk outside Keystore or any log.

Explicit non-goals (each deliberate, do not "fix" them silently):

- Not plausible deniability against a determined examiner: applied digests,
  provider metadata, and the APK itself are permanent traces.
- Not protection against the person operating the unlocked device: the
  confirmation gate is an intent gate, not a credential. The 30-day expiry is
  a convenience bound, not a security control. The injected clock is a test
  seam, not a boundary.
- Not confidentiality from OpenRouter or the pinned provider for the bytes the
  request must send; ZDR-preferred is a preference, not a proof.
- Not forensic resistance against same-UID code, reflection, or a rooted OS.
- Not recall of applied digests. Fixed: apply is irrevocable.

Capability shorthand (from GPT-5.2): C1 casual viewer, C2 power user (ADB,
backups), C3 forensic image, C4 platform/OS, C5 network/provider. This model
targets C1-C2 strongly, C3 partially (crypto + CE storage), and explicitly does
not claim C4-C5 beyond minimization.

## 3. The sacrifice set (sign-off item)

Only when a DIGEST-policy digest is applied, and only these:

- S5 for the folded backlog period (a session happened; apply time correlates
  with the cooldown/approval gate, not the session end - the retired stop
  immediacy path is gone with the stop channel; see R15/P16);
- S6 = exactly the digest fields in `docs/digest-schema.md` v3 (six canonical
  vectors: closeness_band x adult_emulation; each accepted field is an accepted
  sacrifice - a field not written there is not accepted);
- irrevocability: the applied copy survives variant deletion and backup.

Recipients: main-app store, main-app UI, main-app backups, anyone shown the
main app — and (ASSUMPTION) the main companion's model provider, since an
applied digest can enter main-app prompts. Not sacrificed with it: S1-S4, S8,
S7, K1-K4. Necessary non-digest disclosures that must not be mistaken for
closed channels: provider request/response (S1, S3, and S2/S4 if memories or
persona name are packed into context), provider metadata (S5-as-call, S8), and
the APK (S9).

## 4. Adversaries

| ID | Adversary | Capability | Outcome |
|---|---|---|---|
| A1 | Person operating the unlocked device | Full UI | R1: sees S1-S4 via module UI if gate passed; screenshots limited by FLAG_SECURE |
| A2 | Person the owner shows the main app to | Reads main-app state | R2: sees applied S5/S6 only; nothing else exists to see |
| A3 | Holder of cloud backup / transfer image | Reads backup set | Module tree excluded (platform + test); applied digests still in main-app backup (R2) |
| A4 | Offline forensic image | Reads flash | CE storage + hardware K2 stop decryption while locked; namespace names neutral (R8: existence visible) |
| A5 | Main app, same process | Same UID | R4: build rules stop imports and Keystore reach, not reflection/shared heap |
| A6 | Pinned model provider, malicious or sloppy | Sees request bodies | R5: necessary disclosure; assembler rule stops model text reaching the digest |
| A7 | OpenRouter | Sees bodies, metadata, K3 | R5/R10: TLS terminates there; module key separates billing, not visibility |
| A8 | Crash/analytics pipeline | Receives attached data | Zero module analytics; crash fields carry no S1-S4, S8, or key aliases |
| A9 | Keyboard/IME/autofill | Sees keystrokes | no-personalized-learning + autofill off (partial, R6); malicious IME out of scope (O4) |
| A10 | Other unprivileged apps | No storage access | UID separation; nothing exported; no clipboard writes |
| A11 | Network observer (ISP/VPN) | Sees destinations, sizes, timing | TLS + system-CAs-only config; metadata still visible (R12); no pinning in v1 |
| A12 | User-enabled accessibility / notification listener | Reads screen / notifications | Zero module notifications; silent apply; on-screen text to a granted helper is R6/O4 |
| A13 | Authorized ADB | logcat, JDWP, run-as | No content logs in any build type; release not debuggable (R13: debug builds weaker) |
| A14 | APK reader | Decompiles | R14: S9 not a confidentiality target; no user data in assets |
| A15 | OEM clone/transfer tool | May ignore backup rules | R7: content still needs K2 |
| A16 | Sloppy in-process dependency | Logs or dials out | Log ban + egress allowlist (partial; malicious toolchain is O6) |

## 5. Controls by owning document

Each control has exactly one owner doc; enforcement is BUILD (ArchUnit/Konsist,
lint, manifest/Gradle), TEST (JVM suite owned by `docs/integration-test-plan.md`),
or PLATFORM (Android behavior).

- `docs/contract.md`: boundary API (one-shot snapshot in, 0-or-1 digest out);
  digest type constraints; ArchUnit/Konsist dependency rule (module internals
  not importable by the main app except the contract return type); Keystore
  API imports only in the two facades, module aliases prefixed `c2.`, main
  facade refuses that prefix and exposes no list-aliases method; OpenRouter-
  only egress; pinned model; no exported module components; no session-open
  event persisted by the main app for any policy.
- `docs/variant-isolation.md`: per-variant namespaces and DEKs; CE storage, not
  direct-boot aware; backup + device-transfer exclusion covering DB, WAL, shm,
  caches, pending digests, wrapped blobs; crypto-shred; neutral path segments
  (`c2` / variant uuid / role enum — no user-controlled string in any path or
  key alias); per-variant spend records.
- `docs/leakfilter.md` + `docs/digest-schema.md`: the equality allowlist; no
  string/char-sequence/byte-array field in the digest type; digest assembler is
  module code only (model text is never an input); zero notifications; no
  selectable text or copy/share; FLAG_SECURE on module windows; no content
  logs in any build type; crash-field bans; cleartext disabled, system-CAs-only.
- `docs/integration-test-plan.md`: the proof obligations (sentinel rule: a
  distinct >=16-character token planted in each asset under test must be absent
  from every channel claimed to stop it).

Controls that must NOT be cited as stopping anything: the confirmation gate,
the 30-day expiry, the injected clock, the ZDR preference, the pinned model.

## 6. Residual risks accepted (R1-R18)

| ID | What still leaks | Why it remains |
|---|---|---|
| R1 | Full S1-S4 to whoever operates the unlocked device | The gate is not a credential |
| R2 | S5 + the v3 digest fields (band + adult_emulation), forever, including main-app backups and the main companion's provider | Wide digest; apply irrevocable |
| R3 | Applied digests survive variant deletion | Cannot recall |
| R4 | Live S1-S4 in shared memory; Keystore reach via reflection/JNI | Same-process; build rules do not bind reflection |
| R5 | Request bodies and metadata to provider + OpenRouter, and their logs | Inference requires sending the bytes; ZDR not provable client-side |
| R6 | Keystrokes and on-screen text to IME vendor / granted a11y service | Platform offers hints, not guarantees |
| R7 | Module file bytes to an OEM transfer tool | Exclusion binds AOSP backup, not vendor tools; bytes still need K2 |
| R8 | Existence of the module namespace, file sizes, mtimes | Neutral names hide S4, not the tree |
| R9 | Ciphertext remnants after crypto-shred | Shred destroys key usability, not flash blocks |
| R10 | Module-key usage visible on the OpenRouter account | One account, separate key |
| R11 | Possible heap fragments in a native tombstone | OS crash dumps are outside app redaction |
| R12 | Destination, timing, sizes of provider calls | TLS hides bodies, not metadata |
| R13 | Debug builds: JDWP, run-as | Release flags do not apply |
| R14 | S9 (code, default prompts) | Ships in the APK; not a target |
| R15 | Digest-existence timing + signal accumulation, on ONE channel: the digest channel — approved sends at the cooldown cadence (60–360 min, owner-adjustable); observation alphabet {empty} x {COLDER, UNCHANGED, WARMER} x {NONE, EMULATED} = 7 states → log2(7) ≈ 2.807 bits/window and the same ≈2.807-bit instantaneous slot bound → ≈11.23 bits/day ceiling at 360 min, ≈67.38 bits/day at 60 min, damped mainly by the per-crossing approval tap | **IMPLEMENTED — OWNER VERDICT 2025-12-15 (final)**: the stop channel does not exist across the boundary (P18/B3). `stopRequested` is module-internal; a stop-driven close emits via the ordinary gate (cooldown + approval + normal fold by closeness steps) or not at all. P19/B4 added the coarse emulation enum `adult_emulation: NONE | EMULATED` as a required second field beside the untouched band: six canonical vectors accepted by byte-equality, the three band-only v2 vectors retired and rejected (coordinated cutover), 64-bit fold sum (red-team hardening) |
| R16 | Monthly-budget check in `SessionManager.enter()` sums per-variant spend without concurrency isolation; two overlapping session opens could both pass the check | Accepted for a single-user, single-device app (2025-12-15 audit); revisit only if the module ever hosts concurrent opens |
| R17 | Non-digest egress posture is unmitigated until the Android integration phase: logs/`ModelException` payloads, crash reporting, OS backup/device transfer, screenshots/recents, IME learning. A written diagnostics/crash-reporter policy is REQUIRED before any release build; `FLAG_SECURE`, backup exclusion, and crypto-shred land with integration | Deferred knowingly (2025-12-15 audit): until then, real-world privacy is materially weaker than the digest design — do not represent otherwise |
| R18 | The adult_emulation marker is caller-asserted module-internally (SessionManager.exit parameter, same trust level as closenessStep); the module UI must latch it only on actual execution — nothing in the module enforces provenance | Enforcement would need an evidence chain the module does not have; the caller is the owner's own UI (accepted, P19 red-team finding) |

Naming note (2025-12-15 audit): docs say `LeakFilter.validate`; the compiled
implementation is `LeakFilter.parse` (parse-or-null, fail-closed). `parse` is
canonical; earlier references are historical.

Boundary note (2025-12-15 audit): `SessionManager.turn(): String` returns raw
model replies on the module's OWN chat surface — this is the private session
itself, not an egress path across the main-app boundary. The four-vector digest
rule governs what crosses the port, not what the module shows its own user.

## 7. Out of scope (O1-O10)

Root/OS compromise (O1); physical extraction while unlocked and shoulder-
surfing (O2); compromised OpenRouter or provider beyond R5 (O3); malicious IME
or a11y service the owner granted (O4); compromised WebPKI CA, no pinning (O5);
malicious toolchain/dependency (O6); flash-remanence proof after shred (O7);
legal compulsion (O8); other Android users / work profiles / MDM (O9); TEE side
channels (O10).

## 8. Reconciliation log

| Question | GPT-5.2 | Grok 4.7 | Adopted |
|---|---|---|---|
| Asset list | 12 assets, harm-x-likelihood ranking | S1-S9, harm-of-unwanted-disclosure ranking | Grok's S-numbering — it is the one the sacrifice set and sentinel rule reference |
| SEALED semantics | R-API-3 proposed SEALED emits an "opaque sealed blob" the main app may store | SEALED and NONE persist nothing, return zero bytes | Grok's, and GPT's proposal is **rejected as contradicting the fixed owner decision** (SEALED means zero bytes cross) |
| Adversary tiers | C1-C5 capability levels | A1-A16 named adversaries | Both: Grok's A-list for mapping, GPT's C-tiers as shorthand |
| Privacy definition | 5 clauses + non-goals table | 3 clauses + explicit "not this design" denials | Grok's 3 clauses (tighter); GPT's non-goal wording folded in |
| Test bindings | R-*/T-* per control area | T1-T20 with a >=16-char sentinel rule | Grok's sentinel rule adopted; both assertion sets feed the suite |
| Residuals / out-of-scope | 8 residuals, 7 exclusions | R1-R14, O1-O10 with sign-off framing | Grok's, as the sign-off instrument |
