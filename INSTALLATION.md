# Installation

Download the `snapmind-apks` artifact from the latest successful **Build** run under **Actions**
([release v0.1.0](https://github.com/manishn1877/SnapMind/releases/tag/v0.1.0) has the same files; the artifact needs a GitHub sign-in, is a zip, and GitHub deletes artifacts after a retention period), or
build it yourself (see [BUILDING.md](BUILDING.md)). These are test builds signed with a temporary
key: a newer build may only install after uninstalling the old one, which deletes app data. Export a
backup first.

1. Pick the APK: `arm64-v8a` for most phones, `universal` if unsure.
2. Check it against `SHA256SUMS.txt`: `sha256sum -c SHA256SUMS.txt --ignore-missing`.
3. Copy it to the phone, open it, and allow "install unknown apps" for that file manager.
   Or: `adb install app-arm64-v8a-release.apk`.

Minimum Android 8.0 (API 26), target API 35. Only an Android 14 x86_64 emulator has been tested; no
physical phone, and no other Android version. Release APK sizes: arm64 about 15 MB, universal 45 MB.

## Permissions
| Permission | Why | If refused |
|---|---|---|
| Photos (`READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE`) | Find screenshots | Import and share-to-app still work |
| Selected photos only (Android 14+) | Partial access | New screenshots are not seen |
| Notifications | New-screenshot and reminder notices | No notices |
| Display over other apps | Floating bubble only | No bubble |
| Write storage (Android 8-9) | Save edited copies | Cannot save copies |
| Foreground service (special use) | Keeps the bubble on screen | - |
| Boot, wake lock, network state (added by libraries) | WorkManager scheduling | - |

`INTERNET` and `REQUEST_INSTALL_PACKAGES` are used only for in-app updates from GitHub Releases (see docs/UPDATES.md).

## Background limits
Detection uses WorkManager content triggers. Android and phone makers may delay them. After
"Force stop" nothing runs until the app is opened again. Exclude SnapMind from aggressive battery
optimisation if notices arrive late.
