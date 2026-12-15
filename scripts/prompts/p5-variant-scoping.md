# P5 — Variant scoping in ModuleStore

Repo: companion-2. Prerequisite: P1. Spec: `docs/variant-isolation.md`,
sections "Variant entity" and "Scoping rule". Deliberately JVM-scope only.

## Task

1. Introduce a variant entity: opaque module-generated `variantId`, optional
   owner-facing `label` (module-only, never serialized anywhere outbound),
   `outboundPolicy` (SEALED default / DIGEST / NONE), `createdAt`, `lastUsedAt`.
2. Bind every persisted row type in `ModuleStore` (sessions, turns, module
   memories, prompt overrides, policy records, request metadata, spend entries,
   P3's outcome records) to `variantId`. Repositories take `variantId` on every
   call. **No unscoped API exists** — no "list all", no "all variants" query,
   not even internal.
3. A session cannot open without a bound variant id; in-memory session state
   and model-client buffers are per session, never process-global singletons
   (check `ModelClient.kt` and `Session.kt` for static/shared state and remove it).
4. Variant CRUD: create, list (module UI only), set policy, delete.
   Delete at this layer = remove the variant's namespace rows and mark the
   content key destroyed (a stubbed key hook is fine — Keystore is integration-phase).

## Out of scope (integration phase — do not stub beyond a key hook)

Keystore wrapping, CE storage, backup exclusion, WAL/shm file handling.

## Tests

- Open variant A; assert no variant-B row is reachable through A's repositories
  (id mix-up).
- Two concurrent variants do not share in-memory buffers.
- Deleting a variant leaves no readable row of it through any repository.
- Every repository method compiles only with an explicit variantId (the
  unscoped overloads do not exist).

JVM only, `./gradlew :module:test` green. Match existing store style.
