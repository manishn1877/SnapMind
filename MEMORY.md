# Memory

## State (5 December 2026)
* `core/`: compiled and tested here with `core/test-local.sh`: 46 tests, all passing.
* `app/`: written, **never compiled**. A kotlinc pass without the Android SDK showed no syntax
  errors; types and Android APIs are unchecked.
* Environment had no Android SDK and no access to Google Maven. No APK exists.
* GitHub: creating `manishn1877/SnapMind` through the integration failed with 403
  "Resource not accessible by integration". The owner has to create the empty repository.
* Local Git repository on branch `main`.

## Next step
Push to the repository once it exists, watch the Build workflow, fix errors until the `apk` and
`device` jobs pass, commit `app/schemas/`, then update README, FEATURES, TASKS and this file.

## Decisions
Apache-2.0 with no copied code (GPL sources; proprietary ML Kit). No INTERNET permission. WorkManager
content triggers. Default note mode: Suggestion. One `media_title` table. Status changes only by user.

## Pinned versions
Gradle 8.14.3, AGP 8.7.3, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Compose BOM 2024.12.01, Room 2.6.1,
WorkManager 2.10.0, compile/target 35, min 26. Not yet resolved against the repositories.

## Layout
See ARCHITECTURE.md. All files were created in the first session.

## Known issues
None observed in `core` tests. The app is unverified. See FEATURES.md for gaps.
