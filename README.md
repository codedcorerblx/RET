# Roblox Event Tracker (Android)

Roblox-styled tracker for the official Roblox event group (4111519).

| Layer | Language | Job |
|---|---|---|
| UI, service, notifications | **Kotlin** (Jetpack Compose) | 4 tabs, WebView login, foreground monitor |
| Keystore cookie vault, JNI bridge | **Java** | AES-256-GCM encrypted `.ROBLOSECURITY`, `NativeBridge` |
| Networking, JSON, presence/badge/game matching | **Rust** (`rust/`) | parallel fetching via threads, one JNI entry point |

## Build
Push to GitHub: `.github/workflows/build.yml` compiles Rust for 3 ABIs with `cargo-ndk`, then runs Gradle and uploads `EventTracker.apk` as an artifact (tags `v*` also create a Release).
Optional repo secrets for a stable signing key: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (otherwise the debug key is used).

Local: `cd rust && cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release`, then open in Android Studio.

## Features
Overview (alerts, badge progress, play time, live stars) - Games (age, NEW / ENDED? tags, completion, offline cache, screenshots, per-game alerts) - Badge hub (missing badges by rarity, wishlist) - Stars & Admins (drag to reorder, pin, mute, activity-by-hour history, server size) - Settings (digest, quiet hours, smart polling, themes, backup) - Debug tab (service status, loop timings, rate-limit state, request log, test notifications) - home-screen widget and Quick Settings tile.

## Signing (updates without uninstalling)
CI signs every build with the same key (`signing/ci-release.jks`, committed so it works out of the box) and uses the run number as `versionCode`, so each APK installs as an update. Because that key is public in the repo, if the repo is public replace it with your own: generate a keystore, base64 it into the `KEYSTORE_BASE64` secret and set `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Backup
Settings -> Backup exports people, pins, mutes, settings, known games and play time to a `.rbxbak` file (PBKDF2 -> AES-256-GCM, passphrase required). The login cookie is never exported.

## Icon
`tools/make_icon.py` regenerates the adaptive icon vectors (incl. themed/monochrome layer).

## Notes / limits
- Presence, favorites and badge ownership need login (Roblox returns nothing useful to anonymous presence calls).
- Roblox has no play-time API: "time in event games" is counted locally while presence is being polled.
- Presence only reveals the game if the person's privacy allows it; hidden joins show as Online.
- Intervals have a 30 s floor; checks run in a foreground service (WorkManager can't go below 15 min).
- Unofficial endpoints can change or rate-limit. Treat the cookie like a password.
