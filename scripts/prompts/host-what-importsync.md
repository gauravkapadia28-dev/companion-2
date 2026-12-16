# WHAT: Host-side Import and Sync for the companion-2 bridge

The module now exposes Import and Sync operations on its public API. The host
app needs to make these operations reachable from the module's own top screen.

## What needs to change in the host

1. The module's top screen must show two user actions: **Import** and **Sync**.
2. **Import** must invoke the module's import operation and surface its result:
   - success: the new entry is created; show a confirmation;
   - duplicate source: show a message pointing the user to Sync;
   - gate closed: show the module's lock message;
   - no snapshot: show the "no companion yet" message.
3. **Sync** must show a confirm dialog before invoking the module's sync
   operation. The dialog's confirmation feeds the operation's `confirmed` flag.
   Cancelling the dialog must not sync.
4. Sync must remain strictly manual: no automatic, scheduled, background, or
   opportunistic re-pull of the snapshot. The only triggers are a session open
   (existing) and an explicit tap on Import/Sync.
5. The buttons must be reachable from the module's own top screen. Host
   home/settings placement is a separate owner decision and is not part of this
   change.

## What must not change

- No changes to the main app's storage, keys, OpenRouter client, or app-only
  types.
- No automatic sync triggers.
- No new counters or timestamps beyond the entry's own created/updated markers.