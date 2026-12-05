# Installation

**No APK has been produced yet.** Build one first (see [BUILDING.md](BUILDING.md)).

1. Pick the APK: `arm64-v8a` for most phones, `universal` if unsure.
2. Check it against `SHA256SUMS.txt`: `sha256sum -c SHA256SUMS.txt --ignore-missing`.
3. Copy it to the phone, open it, and allow "install unknown apps" for that file manager.
   Or: `adb install app-arm64-v8a-release.apk`.

Minimum Android 8.0 (API 26). Target API 35. No device has been tested.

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

`INTERNET` is removed from the manifest.

## Background limits
Detection uses WorkManager content triggers. Android and phone makers may delay them. After
"Force stop" nothing runs until the app is opened again. Exclude SnapMind from aggressive battery
optimisation if notices arrive late.
