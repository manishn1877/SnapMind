# Changelog

## 0.3.0 (6 December 2026)
* Home page removed: the Gallery is the start screen, grouped by Today / Yesterday / month, with rounded animated tiles; Collections, Links, Reminders, Similar images, Updates and Settings are in its menu.
* Review queue and "waiting for approval" lists removed. SnapMind no longer asks you to approve anything.
* Smart Notes are created only for screenshots with one clear subject (shopping, programming, travel, education) at 60% confidence or more. Times, social posts, chats and loose text no longer become notes. Settings has "Tidy up old automatic notes".
* Anime, movie and TV screenshots are filed in a Watch album instead of the main gallery (reversible in Settings).
* Watch lists sort themselves: Watching, Planned, On hold, Completed, Dropped, A-Z inside each; other sort orders remain.
* Animation: list and grid items animate into place, selection and card resizing animate; all of it follows "Reduce animations".
* "Remove from SnapMind" action removed from the gallery selection bar.
* Notes cards redesigned (rounded, pinned cards raised).
* CI: the emulator job now waits for the build/unit-test/lint job; documentation-only changes skip CI.
* Version numbering corrected: the build previously published as v0.2.0 reported 2.0.0 internally.

## 0.2.0 (6 December 2026, was labelled 2.0.0 inside the app)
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
