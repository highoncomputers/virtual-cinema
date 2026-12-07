# Testing

## What runs automatically

```bash
bash tests/run-tests.sh
```

- `LogicTest` — invitation code generation (2000 samples), normalisation, validation,
  `host:port` parsing, ambiguous-character exclusion.
- `RelayTest` — starts the real relay on an ephemeral port and checks: invalid code refused,
  two clients pair, frames are forwarded byte-exact, a third client gets `ERR full`, a disconnect
  produces `peer_left` for the remaining client, and the room is cleaned up afterwards.

## What runs in CI

`.github/workflows/android.yml`:

1. `tests/run-tests.sh` on ubuntu + JDK 17.
2. Android SDK install, then `tools/build-apk.sh android/app`, `aapt2 dump badging`, and upload
   of `app.apk` as an artifact.
3. Relay jar build and upload.

## On-device checklist

Nothing here is claimed as tested until it is checked on two real phones.

### Single device

1. Launch; the home screen shows the painted auditorium and both buttons.
2. *HOST A THEATER* → invitation dialog with a 6-character code.
3. Walk with the joystick; swipe to orbit; `SIT` near a seat and `STAND` again.
4. Tap each emote; the character animates for ~2.4 s.
5. Walk to the screen; `INTERACT WITH SCREEN` appears; tap it.
6. The camera parks in front of the screen and the browser fills exactly the screen area.
7. Back/forward/reload/home/N/address field/bookmarks/fullscreen/close all respond.
8. Close the browser; the character camera returns.
9. `FILM` → demo film: the picture appears on the screen, audio plays, pause/restart/seek work.
10. Load a 4:3 video: pillarboxed, not stretched. Load a 2.39:1 video: fills the screen.

### Two devices, same Wi-Fi

1. Host shows `192.168.x.y:475xx`. Guest joins with that string.
2. Both see each other's character move smoothly; sitting shows in the other view.
3. Emotes and chat arrive on the other phone.
4. FILM on one device: the other starts the same film (URL sources only).
5. Pause/seek on one: the other follows within a frame or two.
6. MIC ON on both: voices are audible; mute stops the microphone.
7. Turn off Wi-Fi on the guest mid-session, turn it back on: status shows reconnecting.

### Two devices, different networks (relay)

Same as above with a relay address in Settings. Confirm the status chip says
`CONNECTED · RELAY` and note the measured latency.

### Edge cases

- Third phone joins the same room → `ROOM FULL` message, nobody is disturbed.
- Wrong code → the relay answers `ERR code`, the app shows an error instead of hanging.
- Host leaves → guest is told the guest left / connection lost; rejoining works.
- Relay stopped → guest shows "Relay unreachable" and retries.

## Reporting a failure

Include: phone model, Android version, WebView version (Settings → Apps → Android System WebView),
the status chip text, and `adb logcat -s VCNet AndroidRuntime` output if available.
