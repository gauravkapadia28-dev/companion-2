# P2 — Implement LeakFilter: the compiled four-vector equality allowlist

Repo: companion-2. Prerequisite: P1 done (`DigestV2` exists in `Contract.kt`).
This is the most load-bearing component in the module; be exact, not clever.

## Source of truth

`docs/digest-schema.md` sections 4, 5 and 6 (assertions 1-5). Read them first.
`docs/leakfilter.md` gives the role and "why no configuration can weaken it".

## Task

New file `module/src/main/kotlin/com/companion2/module/LeakFilter.kt`:

1. **Serialized acceptance**: a function accepting a UTF-8 string returns the
   parsed `DigestV2` only if the input is byte-identical to one of the four
   canonical strings (listed verbatim in docs/digest-schema.md section 4).
   Everything else is rejected — no lenient JSON, no coercion, no whitespace
   tolerance, no BOM, no key reorder, no `"2"`/`2.0`/`02`, no case variants, no
   homoglyph passes. Fast path: length must be in {68, 71, 72} before any parse.
2. **In-process acceptance**: a function accepting `DigestV2` returns it only if
   the cross-field dominance rule holds (`stopRequested=YES` forces
   `closenessBand=UNCHANGED`; `COLDER|WARMER`+`YES` is rejected, never coerced).
3. **Failure semantics**: rejection returns null/throws a typed result — never
   logs, never persists, never includes the rejected payload in any exception
   message (the payload may be an attempted leak).
4. **No registration API**: the four vectors are compiled constants. No
   function may accept a field name, token, string, or schema extension. The
   public surface is exactly: parse-serialized, validate-in-process. Nothing else.
5. Kotlin implementation note: byte-identity means compare `toByteArray(Charsets.UTF_8)`
   against the constant arrays, not string equals (guards against encoding drift).

## Tests (new file under module/src/test/)

Implement docs/digest-schema.md section 6, assertions 1-5, concretely:

- each of the 4 canonical strings accepted, round-trips to the right enum values;
- rejection corpus: unknown key, missing key, wrong type, `"2"`, `2.0`, `02`,
  `1`, `3`, `0`, `-1`, case variants (`warmer`, `yes`), Unicode lookalike of
  `WARMER`, inserted space, leading BOM, key reorder, duplicate keys, length
  not in {68,71,72}, legal-length non-canonical bytes, nested object, array,
  null component, `COLDER`+`YES`, `WARMER`+`YES`, every v1 field name
  (`turn_count`, `duration_bucket`, `day_of_week`, `closeness_delta`,
  `asked_to_stop`, `flags`), a v1+v2 hybrid payload;
- subclass/Map/JSON-tree rejection for the in-process check (use a `Map` and a
  kotlinx JSON element — do not need reflection tricks);
- rejection is silent: no exception message contains the input.

## Constraints

- No Android SDK, no reflection, no config reads, no Clock (this filter is
  time-free). Pure JVM, `./gradlew :module:test` green.
- Match the existing style (small file, KDoc on the invariant, no frameworks).
- Do not touch ModuleStore/Session/Gate; do not wire LeakFilter into them (P3 does).
