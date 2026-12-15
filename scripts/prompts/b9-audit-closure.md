# B9 — close the audit findings (regression tests + explicit guards)

Five targeted audits ran. Audit 1 (consent lifecycle) is APPROVED. Audits 2-5
returned NEEDS_FIX with these concrete items. Fix them exactly; minimal diffs;
output only the three files listed.

## Findings to close

A. PrivateStorageTest (file 1) — add these tests (pure JVM, PassthroughCodec,
temp dir, existing style):
  1. deleted-variant rejection: delete variant, then get/put/turns/sessions/addTurn
     for that id must not recreate its file or metadata (file must stay gone).
  2. no cross-variant reads: variant A's turns/kv are invisible through variant B.
  3. no readable remnants: after deleteVariant the variant file does not exist on disk.
  4. corrupt per-variant file: garbage bytes over variant-<id>.json -> fresh empty
     state for that variant, no throw, other variants unaffected.

B. PrivateScreens.kt (file 2) — two small guards:
  1. PrivateChatScreen: before opening/resuming a session, verify the variant still
     exists (runtime.moduleStore().variant(variantId) != null); if not, show "This
     variant no longer exists." with a Back button (do not load turns).
  2. PrivateGateScreen: after unlock, only call onUnlocked when gate.isOpen is
     actually true (verify the return value, don't assume).
  Keep every existing behavior; wrap in runCatching as the file already does.

C. BridgeCompanionPortTest (file 3) — add one test: canonicalDigestJson returns null
  for every non-canonical DigestV3-ish tamper (already partly there; ensure a test
  named like `tampered digest strings fail the canonical check` exists and covers
  extra space, field order, added field, wrong schema version, wrong enum value).

## Notes

- The bridge's slot atomicity/corruption/no-logging behavior is already tested in
  the MAIN-APP core suite (IntimacyBridgeTest) — do not duplicate it here; do not
  touch core or module files.
- The module already folds only DIGEST-policy outcomes (foldDigest filters on
  policy == DIGEST), so SEALED variants cannot emit — do not change the module.
- Output exactly three complete files:
  app/src/test/java/com/companionapp/privatechat/PrivateStorageTest.kt
  app/src/main/java/com/companionapp/privatechat/PrivateScreens.kt
  app/src/test/java/com/companionapp/privatechat/BridgeCompanionPortTest.kt
