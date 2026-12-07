# Development status

Updated for build `0.1.0-alpha1`. "Tested" means a command in this repository was run and its
output checked — not that it was assumed to work.

## Implemented and tested

| Item | How it was verified |
|---|---|
| Invitation-code rules (format, normalisation, host:port parsing) | `tests/run-tests.sh` → `LogicTest`, 2000 generated codes |
| Relay pairing, forwarding, third-participant refusal, disconnect notice, room cleanup | `tests/run-tests.sh` → `RelayTest` (real sockets) |
| Project configuration (manifest, resources, package) | `tools/build-apk.sh` compiles, dexes, packages and signs without warnings that break the build |

## Implemented, needs on-device confirmation

These are written and compile, but could not be exercised from the build machine (no display,
no GL, no camera, no second phone):

| Item | What to check on the phone |
|---|---|
| Home screen look and button flow | open app, portrait, host/join dialogs |
| 3D theatre render (room, screen, seats, lights, avatars) | enter a theatre, check lighting and no z-fighting |
| Joystick, run, camera orbit, collisions, sit/stand | walk around, sit, stand, walk into a seat |
| Emotes (wave, nod, thumbs up, laugh, clap, heart) | each button visibly animates the character |
| Film on the screen + letterboxing | load the demo film and a 4:3 file |
| Media sync between two phones | pause/seek on one, watch the other |
| Browser overlay alignment and toolbar | walk to the screen, INTERACT, verify the page covers the screen exactly |
| Netflix shortcut and the site's own support message | tap N, read what netflix.com says on this device |
| Voice chat | two phones in a room, MIC ON, speak |
| Relay across networks | one phone on Wi-Fi, one on mobile data |

## In progress

- Two-phone end-to-end test (movement sync, media sync, voice) — needs a second device.
- Reconnect polish: guest auto-retry exists, but the UI does not yet distinguish
  "relay down" from "host left".

## Blocked by external limitations

- **Netflix inside the 3D screen** — WebView cannot be sampled as a texture and DRM video is a
  protected surface. Documented in [BROWSER_AND_NETFLIX.md](BROWSER_AND_NETFLIX.md).
- **Godot engine** — no Godot binary, editor or export templates can be installed in this
  toolchain. The 3D engine is written directly in OpenGL ES 2.0.
- **WebRTC / TURN / Coturn** — no libwebrtc for this build system. Replaced by the TCP relay,
  which achieves cross-network play without peer negotiation.
- **Oracle Cloud account** — free relay hosting needs an account the project owner creates.

## Not implemented

| Item | Note |
|---|---|
| Camera face on the character's head (Phase 7) | Needs Camera2 → face tracker → GL texture pipeline. The avatar keeps a stylised face; no placeholder is claimed to be tracking. |
| Seek synchronisation while a remote user drags continuously | seeks sync on release, not during the drag |
| Downloading films to both devices | local files are not transferred; URL sources are shared |
| Room PIN / encryption beyond the code | codes identify rooms, they are not cryptographic secrets |
| Release signing / Play Store packaging | debug-signed APK only |
| Multiple languages | English UI |
