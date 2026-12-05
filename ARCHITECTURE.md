# Architecture

```
core/  pure Kotlin, no Android: links, categories, titles, notes, search parsing, image maths
app/
  data/        Room entities, DAOs, Repository (all multi-table writes), Backup, Settings
  processing/  MediaStore sync, import, OCR, WorkManager jobs, notifications, reminders
  editor/      edit operations, renderer, stitch/collage/PDF
  overlay/     optional bubble service
  ui/          Compose screens
```

## Flow
MediaStore change -> `ScanWorker` -> `Library.sync` (unique content URI) -> `OcrWorker` ->
`Repository.ingest` -> `ScreenshotAnalyzer` (core) -> links, tags, search index, then notes and
watchlist entries or suggestions, depending on the note mode. One transaction per screenshot.

## Choices
* **Rules in a separate module** so they can be tested without a device.
* **No ViewModels or DI framework yet.** Screens observe Room flows directly; writes run in an
  application scope whose errors are shown to the user. Introducing ViewModels is a sensible next
  refactor as screens grow.
* **WorkManager content triggers** instead of a permanent service: less battery, survives reboot,
  but timing is up to Android.
* **SharedPreferences** for settings; WorkManager's own store tracks jobs, and each screenshot keeps
  its OCR state and attempt count.
* **Edits are a replayable list of operations** in relative coordinates; originals are never written.
* **Desktop:** `core` is portable. No desktop UI exists.

## Risks
Uncompiled Android code; OEM background restrictions; Android 14 partial photo access; overlay and
foreground-service rules changing between releases; rule-based extraction quality on real
screenshots; memory use on very long images.
