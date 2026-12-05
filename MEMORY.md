# Memory

## State (5 December 2026)
* Repository: github.com/manishn1877/SnapMind (**public**). The owner created it; the integration cannot
  create repositories.
* CI builds on `main`: unit tests, debug/release APKs, lint, emulator tests, smoke test.
* No release yet: pushing tag `v0.1.0` from the session was refused (HTTP 403). The owner can
  publish a release with that tag in the web page; the workflow then attaches the APKs and notes.
* Repository About (description, topics) cannot be changed from the session (proxy refuses
  settings writes).
* No physical device has been tried.

## Fixed this session
1. `Images.bounds` treated the null that `inJustDecodeBounds` returns as failure, so no image could
   be read. Found by the OCR instrumented test.
2. Lint `ProduceStateDoesNotAssignValue` in the duplicates screen.
3. Parallel KSP tasks corrupted the Room schema; now uses the Room Gradle plugin.

## Environment notes
No Android SDK locally; `core/test-local.sh` runs core tests. CI job logs are readable with `gh api`;
artifact downloads are blocked by the proxy.

## Known issues and gaps
No failing tests. `withoutPermissionScanningDoesNothing` asserts only when photo access is absent, so
it may check nothing in a run where another test granted it. Lint reports warnings (46 at last count
of the first run). Release signing uses a throwaway debug key. See FEATURES.md.

## Next steps
Try the APK on a real phone; set up a stable signing key; test reboot, notifications and permissions.

## Decisions
Apache-2.0 with no copied code. No INTERNET permission. WorkManager content triggers. Default note
mode Suggestion. One `media_title` table. Status changes only by the user.

## Versions
Gradle 8.14.3, AGP 8.7.3, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Compose BOM 2024.12.01, Room 2.6.1,
WorkManager 2.10.0, compile/target 35, min 26.
