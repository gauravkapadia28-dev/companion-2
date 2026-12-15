# LeakFilter — digest outbound filter

Status: draft, synthesized from the GPT-5.2 and Grok 4.7 consultant reviews
(`scripts/consultant_out/r2/`), updated after the detailing phase. The digest
**schema is now locked** in `docs/digest-schema.md` — the field table below is
kept only as the record of what v1 proposed and v2 removed. The filter's role,
rules, and test requirements still apply, with one strengthening: v2 acceptance
is byte-equality against four canonical strings, not structural validation.
Nothing here is implemented yet.

## Purpose

When the outbound policy is `DIGEST`, the module may hand the main app one digest
per session. The digest is the only channel through which private-mode information
can reach the companion app. LeakFilter is the compiled-code validator that decides
what may cross. Its governing invariant:

> No user-provided or model-generated free text ever leaves the module.

"Redact the explicit stuff" is not the goal. The goal is that nothing re-identifying
or sensitive can cross at all, so the filter is an *allowlist*, not a denylist.

## Digest schema (SUPERSEDED — see docs/digest-schema.md)

The v1 draft below is **superseded**. The detailing phase (GPT-5.2 + Grok 4.7)
removed every count-, time-, and set-valued field — each is a description
channel over time — and locked a cooldown-window aggregate of exactly three fields
(`schema_version`, `closeness_band`, `stop_requested`) with a four-vector
byte-equality allowlist. The v1 table is retained as the record of what was
rejected and why; the rejection reasons in `docs/digest-schema.md` section on
exclusions carry the argument.

Allowed fields (all optional, all bounded):

| Field | Type | Constraint |
|---|---|---|
| `turn_count` | int | 0..1000 |
| `duration_bucket` | enum | <5m, 5-30m, 30-120m, >120m |
| `day_of_week` | enum | MON..SUN (coarse time only, never exact timestamps) |
| `closeness_delta` | int | -2..+2 |
| `asked_to_stop` | bool | — |
| `flags` | set | predefined tag IDs from a compiled enum (e.g. `INTENT_ROMANCE`, `MOOD_FLIRTY`); max 8; no custom tags |

Everything else is rejected:

- Any free-text field, including `summary`, `notes`, `highlights`, `mood_text`.
- Any quoted content, names, initials, places, handles, URLs, emails, phone numbers.
- Any base64/hex/encoded blobs, or strings longer than the enum names above
  (in practice: no string fields at all beyond enum names).
- High-entropy payloads: long arrays, big numbers, nested objects beyond one level.
- Unknown fields, duplicate fields, non-canonical number formats.

## Normalization and rejection rules

- Canonicalize Unicode (NFKC) before validation; reject confusable/homoglyph input.
- Reject on any rule violation — the digest is dropped entirely, never "partially
  accepted". A rejected digest writes nothing to the main app, including on
  exceptions in the receiving path.
- The receiver in the main app must also ignore unknown fields (defense on both sides).

## Why "no configuration can weaken it"

- The schema and allowlist live in module source, compiled in. Neither the main
  app's settings, PromptPack contents, the model choice, nor remote config can
  change what the filter accepts. In v2 the allowlist is a fixed set of four
  canonical byte strings with **no registration API**: reflection, config, or
  prompt content cannot add a field, token, or byte.
- The pinned OpenRouter model may produce the digest *values* (the fold inputs),
  but only the three enum fields are expressible — there is no field a model
  could smuggle text through, and the digest assembler takes no model text as
  input.

## Test requirements (see integration-test-plan.md for the harness)

1. **Corpus tests** — curated bypass attempts must be rejected: names/addresses,
   obfuscated explicit content, base64, unicode homoglyphs, leetspeak, nested JSON,
   oversize payloads, unknown fields.
2. **Property/fuzz tests** — randomly mutated JSON (extra fields, big arrays, weird
   unicode, numeric encodings) must be rejected unless it matches the schema.
3. **Differential tests** — hostile LLM generation: prompt the model to encode
   conversation content into numbers or tags; assert every produced digest either
   validates as pure metadata or is rejected.
4. **Config-invariance tests** — vary every configuration input (PromptPack path,
   model id, app settings); assert the accept/reject set is byte-for-byte identical.
5. **Round-trip rule** — any accepted digest must re-serialize identically from its
   typed struct (no hidden channels via formatting).

## Open product decisions (resolved since this draft)

- DIGEST mode exists in v1 as a per-variant outbound policy (`SEALED` default);
  the owner chooses per variant. With the v2 schema the filter surface is four
  canonical strings.
- The v1 tag enum is gone: sets of tone tags were judged act-adjacent
  ("metadata is content") and removed. Tone continuity is carried by
  `closeness_band` alone.
