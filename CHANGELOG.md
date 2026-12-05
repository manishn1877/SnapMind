# Changelog

## Unreleased
* Expanded README, release notes, issue and pull request templates, NOTICE.

## 0.1.0 (5 December 2026, test build, published as a pre-release)
* Core intelligence library with 46 passing unit tests.
* First Android app: detection, OCR, notes, watchlists, gallery, search, links, collections,
  editor, bubble, reminders, backup.
* CI with unit tests, lint, APKs, emulator tests and a release smoke test.
* Fixed before release: every image decode failed, so no text could be read.
* Fixed: a lint error, and a build race that corrupted the Room schema.
