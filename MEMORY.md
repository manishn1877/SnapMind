# Memory

## State (5 December 2026)
* Repository: github.com/manishn1877/SnapMind (**public**). The owner created it; the integration cannot
  create repositories.
* CI builds on `main`: unit tests, debug/release APKs, lint, emulator tests, smoke test.
* Release `v0.1.0` (pre-release, tag at b966968) was published by the owner; the workflow attached
  8 APKs, SHA256SUMS.txt and the notes.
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
Apache-2.0 with no copied code. INTERNET only for opt-in GitHub update checks (2.0). WorkManager content triggers. Default note
mode Suggestion. One `media_title` table. Status changes only by the user.

## Versions
Gradle 8.14.3, AGP 8.7.3, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Compose BOM 2024.12.01, Room 2.6.1,
WorkManager 2.10.0, compile/target 35, min 26.

## 2.0 (6 Dec 2026)
* Version 2.0.0 (code 2). DB v2, `MIGRATION_1_2` is additive. Statuses: PLANNED, WATCHING, COMPLETED, ON_HOLD, DROPPED (legacy UNWATCHED/WATCHED map in `WatchStatus.from`).
* New core: Vocabulary.kt, Review.kt (ConfidenceModel, DataSource), Versions.kt (Version, UpdateCheck, Checksums). 56 core tests.
* Updater in `update/`: Updater.kt (check, resumable download, SHA-256, installer), UpdateWorker.kt (opt-in daily check).
* Release asset names `SnapMind-<version>-<abi>.apk`, release builds only; `SHA256SUMS.txt` published. Workflow reads secrets SNAPMIND_KEYSTORE_B64, _PASSWORD, KEY_ALIAS, KEY_PASSWORD.
* Lessons: a local named `app` shadows the `app.snapmind` package (use imports); Room params must not be Java keywords; entity `defaultValue` must match ALTER TABLE columns; `printToString(Int.MAX_VALUE)` prints only the root; skeleton is static (no infinite animation).
* Emulator in CI is 320x640 px; "Add word" FAB text was not found by the test, so it checks the Flashcards button instead.

## 0.3.0 (6 Dec 2026)
* Version 0.3.0 (code 3). No DB change. v0.2.0 reports versionName 2.0.0, so the in-app updater will not offer 0.3.0 over it (manual install once).
* Home and review queue removed. Gallery is start destination "gallery"; ShotGrid has `grouped` (DateLabels). AutoNotePolicy (core) decides which categories may make notes. Default note mode AUTOMATIC, SUGGESTION retired. Watch screenshots tucked via `tuckWatchShots`.
* Suggestion entity/table remain in the schema (no migration) but nothing writes them; `clearSuggestions()` is used on tidy-up.
* CI: device job needs apk job. Work on a branch + PR, merge when green.

## 0.3.1 (8 Dec 2026)
* AutoNotePolicy is now a block-list (chats, payments, social, games, vocabulary, watch) with min confidence 0.3; NoteGenerator emits a short gist instead of all recognised text.
* `Repository.fillNotes()` backfills notes once (pref filledV031) and from Settings. TextSelect.kt: tap-to-select OCR lines over the image (uses stored boxes).
