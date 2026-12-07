# Contributing

## Ground rules

- Never claim a feature works without evidence. Update `docs/FEATURE_STATUS.md` when you verify
  something on a device or in CI.
- The build must stay Gradle-free and AndroidX-free: `tools/build-apk.sh` is the only build.
- Keep the theatre readable on a low-end phone: no per-frame allocations in `GLWorld`, no new
  heavy assets, no new permissions without a documented reason.

## Layout

- `android/app/java/com/buddyapps/virtualcinema/` — one class per responsibility.
- `backend/relay/` — one dependency-free file.
- `tests/` — pure Java, run by `bash tests/run-tests.sh`.
- `docs/` — anything a future maintainer would have to guess otherwise.

## Style

- Java 8 syntax, 4 spaces, no wildcard imports.
- Comments explain *why*, not *what*.
- User-facing strings are plain and short; no marketing language.

## Pull requests

1. `bash tests/run-tests.sh` passes.
2. `bash tools/build-apk.sh android/app` produces an APK.
3. `docs/FEATURE_STATUS.md` reflects reality.
4. If you touched networking, describe which of the scenarios in `docs/TESTING.md` you ran.
