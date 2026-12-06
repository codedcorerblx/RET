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

## Editions
- **Full** (`EventTracker.apk`, `v1.2.N`) - everything.
- **Lite** (`EventTracker-LT.apk`, `v1.2.N-LT`, id `...tracker.lite`) - same features, lighter: no images until you opt in (Settings -> Lite data saver), plain lists, longer default intervals and event cache, on-demand badge scans, arm64 only. Installs next to Full.
- Release channels: tag a commit `v1.2.3` for a **stable** release; every push to `main` is a **beta** pre-release. Settings -> About & updates picks the channel; each edition updates itself with its own APK.
- Release builds are now shrunk with R8 (if a build ever crashes on startup, set `isMinifyEnabled = false` in `app/build.gradle.kts`).

## Games & events
Tracks games from two groups: the official event group (4111519) and **Live on Roblox** (13997470). Every game also shows its scheduled in-game events (Roblox virtual-events API): a carousel on Home / Discover, per-game schedule, LIVE / EVENT SOON tags, and a ranking boost in *Next up*. Schedules are fetched slowly (a few games a minute, cached 15 min) to respect Roblox's rate limit.

## Autopilot (v1.2)
- **Auto-join:** flag people with *Auto-join* in their menu. When they enter an event a cancellable countdown appears and Roblox opens on their server. Guard rails: master switch, cooldown, skips if you're already in an event, honours quiet hours / mute-all / muted people, and a bubble ⚡ kill-switch button. Needs the "Display over other apps" permission (also what lets the app start Roblox from the background).
- **Hot watch:** optional presence loop (1 s minimum; mind the ~60 requests/min limit) for only the first 3 auto-join people.
- **Next up:** Overview card (and bubble 🧭 button) ranking event games by badges left, crowd size, stars present and freshness.

- **Check intervals:** the normal new-game and presence checks can go down to 5 s; values under 30 s show a yellow rate-limit warning.

## Floating bubble
Settings -> Floating bubble. Needs the "Display over other apps" permission (and optionally "Usage access" for the *only while Roblox is open* mode). Tap to fan out four buttons: join the latest star, live-now panel, badge checklist for the game you are in, mute alerts for 1h. Drag to move (snaps to an edge), long-press to hide for an hour. Pie gesture: long-press, slide onto a button, release. The four buttons are configurable (10 actions available). Settings lets you switch back to tap-opens-panel.

## Updates
Every push to `main` publishes a GitHub Release (`build-N`, body `versionCode: N`). The app compares that number with its own build and shows a banner + Download button. The repo name is baked in at build time from `GITHUB_REPOSITORY`, so this only works for CI-built APKs of a public repo.

## Signing (updates without uninstalling)
No key is stored in the repo. Create your own and add four repository secrets (Settings -> Secrets and variables -> Actions): `KEYSTORE_BASE64` (base64 of your .jks), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. The workflow uses them automatically; every build is then signed with the same key and installs as an update. Without the secrets (forks) the debug key is used. Back up your keystore and passwords - losing them means users must uninstall to update.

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
