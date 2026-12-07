# Architecture and technology decisions

## Why not Godot

The brief preferred Godot 4 + GDScript + export templates. This project was bootstrapped on an
Android phone (aarch64 Alpine Linux, 3 CPU cores, no Gradle, no Android Studio, no Godot binary,
no export templates, no possibility of installing the Godot editor). Attempting a Godot build
would have meant shipping a template `.apk` that nobody in this toolchain can produce.

The requirement that survives both versions is: **a real 3D theatre that builds and runs**.
So the 3D layer is plain OpenGL ES 2.0 in Java:

- geometry generated in code (boxes, quads) — no model or texture downloads;
- one shader pair for lit geometry (screen light, ambient, fog), one for 2D textures, one for
  external video textures;
- per-frame draw list ≈ 60 draw calls; no allocations in the draw loop;
- quality setting changes the lighting pass and the screen glow.

`GLWorld` implements `GLSurfaceView.Renderer`; `Scene`/`Avatar` hold the state that the UI
thread writes and the GL thread reads.

## Why a TCP relay instead of WebRTC + TURN

- libwebrtc is not part of the Android framework. Shipping it needs a Gradle/AAR pipeline or a
  large native build, neither of which exists here.
- Both phones connect **outbound** to a relay, so CGNAT, mobile carriers, firewalls and changing
  networks are the relay operator's problem, not the user's. There is no port forwarding.
- The relay pairs exactly two sockets per 6-character room code and forwards opaque frames. It
  cannot decode voice or media.
- Cost: the relay carries voice (~32 kB/s per direction) and state (~1 kB/s). See
  [HOSTING.md](HOSTING.md).

The app also supports a fully direct mode (host opens a port, guest connects) for same-network
play with zero infrastructure. That path is the one that works today without any server.

## Frame protocol

```
[type:1][length:4 big-endian][payload:length]
type 1 = JSON control message
type 2 = voice PCM (16-bit LE, 16 kHz mono, 20 ms frames)
type 3 = keep-alive
```

Control messages: `hello`, `welcome`, `state`, `chat`, `media`, `bye`, `error`, `peer_left`.

`state` is sent at ~12 Hz and contains position, yaw, pose, seat and the active emote. The
receiver interpolates position/yaw every frame, so 12 Hz of network traffic looks smooth.

Media messages carry `cmd` (`load`/`play`/`pause`/`seek`/`stop`), position in ms, aspect ratio,
the source URL when it is shareable, and a title. Local files are not transferred; both people
need a URL source to see the same film (the demo film is a URL).

## Browser on the screen

WebView cannot be rendered into a GL texture. Instead, the app computes the projected screen
quad in window pixels every frame (`GLWorld.computeScreenRect`). While the browser is open the
camera parks in front of the screen, and the WebView is laid out to exactly that rectangle. The
3D renderer keeps drawing the room behind it, so it reads as "the screen is showing a web page".

Consequences, stated plainly:

- it is an aligned 2D overlay, not a texture on a 3D mesh;
- it is flat-on, with no perspective skew from other seating positions;
- DRM-protected video inside WebView renders in the overlay's own surface and is never captured.

## Threads

- UI thread: input, HUD, MediaPlayer, WebView.
- GL thread: rendering, `updateTexImage` for the video surface texture.
- `Net` reader thread: framing, dispatch to UI via `Handler`.
- `Voice` audio thread: `AudioRecord` read loop at urgent priority.

No background services; everything stops in `onPause`/`onDestroy`.
