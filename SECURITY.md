# Security and privacy

## What the app stores

- A display name you type (used only as a label in the room).
- Settings: quality, volumes, relay address, toggles.
- Nothing else. No accounts, no analytics, no crash reporting SDK, no advertising ID.

## Microphone

- Requires the Android permission **and** an explicit `MIC ON` tap inside the theatre.
- Starts only while the theatre is open; `onPause`/`onDestroy` and toggling off stop and release
  `AudioRecord`.
- Frames are 20 ms of PCM in memory, forwarded to the other seat, and dropped. Nothing is
  written to disk or to the network beyond the room socket.
- Echo cancellation and noise suppression are requested when the device exposes them.

## Camera

- Not used in this build. The permission is declared only so the planned face feature can be
  added without a manifest change; no camera API is called anywhere in the code.

## The browser

- Only `http`/`https` are allowed. `file:`, `content:`, `intent:`, `javascript:`, `blob:`,
  `data:` and every other scheme are blocked with a visible message.
- File access, content access, universal file access, popups, mixed content and downloads are
  disabled.
- JavaScript and DOM storage are enabled because most modern sites require them; cookies are
  not persisted as third-party cookies.
- No credentials are read, stored or forwarded. Netflix sign-in happens entirely inside
  netflix.com.
- Safe Browsing is enabled.

## Rooms

- A room accepts at most two sockets. A third gets `ERR full` and is disconnected.
- Codes are 6 characters from an unambiguous alphabet (`A–Z` without `I/O`, `2–9`).
- The relay only forwards frames; it does not store payloads, and it removes empty rooms.
- There is **no end-to-end encryption** beyond TLS if you deploy the relay with it. Treat the
  room as a private conversation between two people, not as a secure channel for secrets.

## Deployment hygiene

- No credentials are committed. The CI workflow uses no secrets; the debug keystore is generated
  inside the runner.
- For release builds, put the signing keystore and passwords in GitHub Secrets
  (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) and never in the repo.
- `local.properties`, keystores, APKs and build output are ignored by `.gitignore`.

## Reporting a problem

Open a private security advisory on the GitHub repository, or an issue without sensitive
details. Do not publish working exploits for the relay.
