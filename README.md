# Virtual Cinema

A private, two-person 3D cinema for Android. You and one other person walk into a small dark
theatre, sit down, talk, and watch the same thing on a giant screen.

This is **not** a video player, a video-call app, or a game. It is a room for two people.

---

## Current state (read this first)

This project is built in phases and every claim below is what is actually in the repository.
The detailed, per-feature table is in [docs/FEATURE_STATUS.md](docs/FEATURE_STATUS.md).

| Area | State |
|---|---|
| Home screen (host / join / settings / about) | Implemented |
| 3D cinema room, giant 2.39:1 screen, two seats, lighting, ambience | Implemented |
| Two characters, joystick movement, run, sit/stand, collisions | Implemented |
| Animations: idle, walk, sit, wave, nod, thumbs up, laugh, clap, heart | Implemented |
| Two-seat rooms, invitation codes, third participant refused | Implemented (relay + direct) |
| Movement sync with interpolation | Implemented |
| Film on the big screen with aspect-ratio letterboxing | Implemented |
| Synchronised play / pause / seek / restart | Implemented |
| In-cinema browser with toolbar, bookmarks, Netflix shortcut | Implemented (aligned overlay, see below) |
| Voice chat (16 kHz PCM over the room socket) | Implemented |
| Text chat / whispers | Implemented |
| Relay server (Java, no dependencies) + Docker Compose | Implemented and tested |
| Camera face on the character's head | **Not implemented** — see limitations |
| WebRTC / TURN | **Not used** — replaced by a TCP relay, see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| Netflix rendered *inside* the 3D screen | **Not possible** with a WebView — see [docs/BROWSER_AND_NETFLIX.md](docs/BROWSER_AND_NETFLIX.md) |
| On-device verification | See [docs/TESTING.md](docs/TESTING.md) — be sceptical of anything not listed there |

## What it looks like

- Home: a painted auditorium, a glowing screen, two seat silhouettes, host/join.
- Theatre: landscape, immersive, first-night ambience. The screen is 16 m wide, 2.39:1.
- Movement: floating joystick, swipe to orbit the camera, `SIT`/`STAND`, six emotes.
- Screen: walk up to it and tap **INTERACT WITH SCREEN**. The camera parks in front of the
  screen and the browser is fitted exactly onto the projected screen rectangle.
- Film: **FILM** → pick a file from the device or the CC-BY demo film. The picture appears on
  the cinema screen; the physical screen shape never distorts the film (letterbox/pillarbox).

## Build

### On a phone (no Gradle, no Android Studio)

```bash
bash tools/build-apk.sh android/app          # -> android/app/build/app.apk
```

### On CI

`.github/workflows/android.yml` runs the tests and builds the debug APK on every push.

### Relay server

```bash
bash tests/run-tests.sh                     # logic + relay integration
javac -d out backend/relay/RelayServer.java && java -cp out RelayServer 47555
# or
docker compose -f backend/docker/docker-compose.yml up --build
```

## How two people connect

1. **Same Wi-Fi (no server needed).** Host taps *HOST A THEATER*, opens the invitation, and
   the app listens on port 47555. The guest taps *JOIN A THEATER* and enters `192.168.x.y:47555`.
2. **Anywhere in the world.** Put the relay on any small server (Oracle Cloud Always Free works)
   as described in [docs/HOSTING.md](docs/HOSTING.md), enter its address in *Settings → Theatre
   server*, and the invitation code is enough. Both phones connect out to the relay, so no
   port forwarding, CGNAT, or router configuration is involved.

## Limitations, honestly

- **Netflix cannot be drawn as a texture on the 3D screen.** WebView does not expose its
  content as a texture, and DRM-protected playback is a protected surface. The N shortcut opens
  the real netflix.com site in the browser that is aligned to the screen while you interact with
  it. That is an honest, legal "browser on the screen" experience, not a 3D-projected video
  texture. Details: [docs/BROWSER_AND_NETFLIX.md](docs/BROWSER_AND_NETFLIX.md).
- **Godot is not used.** The build machine for this project is an Android phone with plain
  `javac`/`d8`; Godot 4 + export templates + the Android plugin chain cannot be installed there.
  The 3D theatre is therefore written directly against OpenGL ES 2.0 in Java — same result,
  fully buildable, no Gradle. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- **No WebRTC/TURN.** Shipping libwebrtc inside this Gradle-less build is not realistic, and a
  relay gives working cross-network connections without any peer-to-peer negotiation. The cost
  is bandwidth on the relay (estimates in [docs/HOSTING.md](docs/HOSTING.md)).
- **Camera face tracking is not implemented.** A face texture needs camera → tracker →
  texture pipeline that this toolchain cannot ship reliably. The character keeps its stylised
  face instead. Tracked as the next milestone.

## Repository layout

```
android/app/            the whole Android app (plain Java, no Gradle, no AndroidX)
  java/com/buddyapps/virtualcinema/
    MainActivity        home screen
    CinemaActivity      theatre, HUD, media, wiring
    GLWorld             OpenGL ES 2.0 renderer (room, screen, seats, characters)
    Scene / Avatar      shared state and character animation
    Net                 room transport (direct TCP or relay), frame protocol
    Voice               microphone/speaker, echo cancellation
    BrowserOverlay      in-screen browser with N shortcut
  res/                  icon + strings
backend/relay/          dependency-free Java relay server
backend/docker/         Dockerfile + docker-compose (with optional TLS terminator)
tests/                  logic tests, relay integration test
tools/build-apk.sh      aapt2 + javac + d8 + apksigner build
docs/                   architecture, hosting, browser/Netflix report, testing, status
```

## Safety and privacy

- Microphone and camera are never started implicitly; microphone needs a tap plus the Android
  permission dialog.
- Nothing is recorded. Voice frames live in memory and are forwarded, never written to disk.
- No Netflix credentials, cookies or tokens are read, stored or transmitted by the app.
- The browser blocks non-`http(s)` schemes (no `file:`, `intent:`, `javascript:`), disables file
  access and content access, refuses downloads, and disables mixed content.
- The relay only forwards opaque frames between exactly two sockets per room.

## Licence

MIT — see [LICENSE](LICENSE). The demo film is *Big Buck Bunny* (CC-BY 3.0, Blender Foundation).
Netflix is a trademark of Netflix, Inc.; this project is not affiliated with Netflix.
