# SnapMind

[![Build](https://github.com/manishn1877/SnapMind/actions/workflows/build.yml/badge.svg)](https://github.com/manishn1877/SnapMind/actions/workflows/build.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84)

**Free, offline-first screenshot intelligence manager for Android.** SnapMind reads your screenshots
on the device and turns them into searchable text, links, notes and watchlists.

> **Early test build.** Unit and emulator tests run in [GitHub Actions](https://github.com/manishn1877/SnapMind/actions).
> It has **not been tried on a physical phone**, and many features have no automated test. See
> [UPGRADE_AUDIT.md](UPGRADE_AUDIT.md).

## What it does

| | |
|---|---|
| **Finds screenshots** | Watches the media library, or import and share images into the app |
| **Reads them offline** | On-device text recognition: Latin, Devanagari, Chinese, Japanese, Korean; reading view and text correction |
| **Reads comment answers** | "Which movie is this?" plus the reply becomes a Movies entry with a two-sentence note |
| **AI (optional)** | Your own API key; recognised text only, off until you agree ([PRIVACY.md](PRIVACY.md)) |
| **Makes notes** | Shopping, programming, travel, payment, chat and general notes with checkboxes |
| **Builds watchlists** | Anime, movies, TV, web series, documentaries, books, games; repeats merge into one entry |
| **Respects your edits** | Re-reading never replaces your text; only you mark something watched |
| **Organises** | Gallery, collections, tags, favourites, optional floating bubble |
| **Searches** | Text, titles, links, tags, and phrases such as "anime I haven't watched" |
| **Notes by hand** | Quick notes, checklists, vocabulary, study, links and ideas, with no screenshot needed |
| **Watch page** | Anime, Movies, TV Shows, Vocabulary with Planned / Watching / Completed / On hold / Dropped |
| **Edits** | Crop, rotate, annotate, redact, stitch, collage, PDF; originals are never overwritten |
| **Stays private** | No accounts, no analytics; internet is used only for update checks and the optional AI reader |

[FEATURES.md](FEATURES.md) says which of these are tested, which are only built, and what is missing.

## Screens

Taken by CI on an Android 14 emulator with made-up test data.

| Topic notes | Reading view | AI reading (off by default) |
|---|---|---|
| <img src="docs/screenshots/notes-movies.png" width="220" alt="Movies tab with a two-sentence note"> | <img src="docs/screenshots/reader.png" width="220" alt="Reading view"> | <img src="docs/screenshots/ai-reading.png" width="220" alt="AI reading settings"> |

## Install

* Latest: [**Releases**](https://github.com/manishn1877/SnapMind/releases). Pick `SnapMind-<version>-arm64-v8a.apk` for most phones.
* Updates: Settings > App updates (see [docs/UPDATES.md](docs/UPDATES.md)); Obtainium works too.
* From the latest build: **Actions** > latest successful **Build** run > `snapmind-apks`
  (needs a GitHub sign-in).

Details and permissions: [INSTALLATION.md](INSTALLATION.md).
Releases are signed with the project key, so they update in place. Export a backup before updating.

## Build

```sh
./gradlew :core:test :app:assembleDebug :app:assembleRelease
./gradlew :app:connectedDebugAndroidTest   # device or emulator
```

JDK 17+ and Android SDK platform 37.1. More in [BUILDING.md](BUILDING.md).

## Project layout

```
core/   pure Kotlin: links, categories, titles, notes, search parsing, image maths
app/    Android: Room, screenshot detection, OCR, editor, bubble, Compose screens
docs/   repository audit, third-party licences, release notes
```

## Documentation

[Features](FEATURES.md) · [Installation](INSTALLATION.md) · [Building](BUILDING.md) ·
[Architecture](ARCHITECTURE.md) · [Database](DATABASE.md) · [OCR and AI](OCR_AND_AI.md) ·
[Privacy](PRIVACY.md) · [Security](SECURITY.md) · [Roadmap](ROADMAP.md) ·
[Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) ·
[Reference audit](docs/REPOSITORY_AUDIT.md) · [Third-party licences](docs/THIRD_PARTY.md)

## Acknowledgements

Feature ideas were informed by [SnapCrop](https://github.com/SysAdminDoc/SnapCrop),
[PixelScreenshots](https://github.com/AKS-Labs/PixelScreenshots) and
[Shots Studio](https://github.com/AnsahMohammad/shots-studio). No code was copied from them, and
SnapMind is not a fork of, or affiliated with, any of them.

## Licence

[Apache-2.0](LICENSE). Google ML Kit, used for text recognition, is free of charge but not open source.
