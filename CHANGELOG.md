# Changelog

## 2.0.0 (6 December 2026)
* Smart Notes card grid with pin, labels, colours, archive, trash with undo, duplicate, multi-select, sort;
  manual notes (quick, checklist, vocabulary, study, link, idea, custom) that need no screenshot.
* Watch page: Anime, Movies, TV Shows, Vocabulary; statuses Planned, Watching, Completed, On hold, Dropped;
  year, genre, source link, merge, re-type. Never auto-completed.
* Vocabulary detection (only word-and-meaning pairs), manual words, flashcards.
* Confidence scoring, review queue, remembered corrections, data-source labels (You / OCR).
* Links manager, gallery date/folder/text filters, accent colour, compact layout, reduced animation.
* In-app updates from GitHub Releases with SHA-256 verification (docs/UPDATES.md). INTERNET is now declared for that only.
* Database v2 with an in-place migration (tested); backup format v2 (still reads v1).
* Release APKs renamed `SnapMind-<version>-<abi>.apk`, release builds only; CI signs with the project key when secrets exist.
* Tests: 56 core unit tests, emulator tests including the 1 -> 2 migration.

## Unreleased
* Expanded README, release notes, issue and pull request templates, NOTICE.

## 0.1.0 (5 December 2026, test build, published as a pre-release)
* Core intelligence library with 56 passing unit tests.
* First Android app: detection, OCR, notes, watchlists, gallery, search, links, collections,
  editor, bubble, reminders, backup.
* CI with unit tests, lint, APKs, emulator tests and a release smoke test.
* Fixed before release: every image decode failed, so no text could be read.
* Fixed: a lint error, and a build race that corrupted the Room schema.
