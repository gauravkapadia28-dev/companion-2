# Host UI bezel spill — diagnosis (WHAT)

## What the owner sees

1. **Top:** the first row of content on a screen is drawn at the physical top edge of
   the display. On phones with a camera cutout / punch-hole or a tall status bar, the
   header (title, status, and the row of navigation buttons) is partly or wholly
   hidden behind the cutout.
2. **Bottom:** the last row of content on a screen is drawn at the physical bottom
   edge. On phones with 3-button or gesture navigation, the composer row sits under
   the navigation bar. The "+" attach control in the private chat composer is clipped
   and its touch target is mostly covered by the navigation bar, so it is barely
   pressable.

## Where it shows up (files and screens)

Main app (host) — findings only, no code changes this session:

- `app/src/main/java/com/companionapp/ui/Root.kt`
  The single root scaffold that hosts every main screen. It is the only place that
  reserves the system safe area, and it reserves it once for the whole stack.
- `app/src/main/java/com/companionapp/ui/ChatScreen.kt`
  The chat screen. The header row (avatar, name, status, Life / Memory / Studio /
  Settings) is the top-most content; the composer row (Photo, message field, Send)
  is the bottom-most content.
- `app/src/main/java/com/companionapp/ui/SettingsScreen.kt`
  The settings screen. `TopBar` (Back / Save) is the top-most content; the long
  scrolling column's last controls are the bottom-most content.
- `app/src/main/java/com/companionapp/ui/Common.kt`
  `TopBar` is shared by Settings and other screens and has no top safe-area
  reservation of its own.

Vendored module screens:

- `module/src/main/kotlin/com/companion2/module/PrivateChatScreen.kt`
  Private chat. The bottom composer holds the "+" attach control.
- `module/src/main/kotlin/com/companion2/module/PrivateGateScreen.kt`
- `module/src/main/kotlin/com/companion2/module/PrivateVariantsScreen.kt`

These are reached through `com.companionapp.privatechat.*` and are rendered outside
the main scaffold's safe-area reservation, so they receive no safe-area reservation
at all. They are the worst case: both the top bar and the bottom composer are flush
with the bezel.

## What is wrong (WHAT, not HOW)

- The UI is laid out edge-to-edge against the physical display. The part of the
  screen that is not covered by the status bar, camera cutout, navigation bar,
  gesture bar, or on-screen keyboard is not kept clear of interactive content.
- The main scaffold reserves that safe area once for the main stack, but the module
  screens are hosted outside that reservation and reserve nothing.
- Each screen assumes it owns the full height of the display and places its top bar
  and its bottom composer at the extreme edges.
- The composer is not kept clear of the keyboard, so typing can cover it.

## What the fix must achieve (acceptance criteria)

- Every screen's content stays inside the part of the screen that is not covered by
  system UI or the cutout: nothing under the camera cutout or status bar at the top;
  nothing under the navigation bar or gesture bar at the bottom.
- The chat composer and the module chat's "+" attach control are fully visible and
  fully tappable above the navigation bar on every navigation mode (3-button and
  gesture).
- The keyboard does not cover the composer; the composer stays reachable while
  typing.
- The safe area is reserved exactly once per screen: no double reservation and no
  gap between the reserved area and the content.
- The module screens get the same safe-area treatment as the main screens.
- The two starter personalities are unchanged. No behaviour, engine, storage, or
  prompt changes.

## Constraints

- The main app's UI code cannot be edited this session; the host-side findings above
  are WHAT only and are handed to the owner as a prompt.
- Only the vendored module files may be changed in code, and only to add safe-area
  handling.