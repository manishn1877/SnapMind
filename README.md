# SnapMind

Free, offline-first screenshot intelligence manager for Android. It reads your screenshots on the
device and turns them into searchable text, links, notes and watchlists.

> **Status: 0.1.0, early test build.** It builds, 46 unit tests and 18 instrumented tests run on
> GitHub Actions, and the release APK passes a smoke test on an Android 14 emulator. It has **not
> been tried on a physical phone**, and many features have no automated test. See
> [TASKS.md](TASKS.md).

Download: **Actions** > latest successful **Build** run > `snapmind-apks`. Most phones need
`app-arm64-v8a-release.apk`. Publishing a release with a `v*` tag attaches the APKs to it.

SnapMind is an independent project. It is not a fork of, or affiliated with, SnapCrop,
PixelScreenshots or Shots Studio.

## Documents

| File | Contents |
|---|---|
| [FEATURES.md](FEATURES.md) | What is implemented and what is not |
| [INSTALLATION.md](INSTALLATION.md) | Installing an APK, permissions |
| [BUILDING.md](BUILDING.md) | Building, testing, releasing |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Modules, data flow, technology choices |
| [DATABASE.md](DATABASE.md) | Tables, relationships, backup, migrations |
| [OCR_AND_AI.md](OCR_AND_AI.md) | Text recognition, rules, limits |
| [PRIVACY.md](PRIVACY.md) / [SECURITY.md](SECURITY.md) | Data handling and threat notes |
| [docs/REPOSITORY_AUDIT.md](docs/REPOSITORY_AUDIT.md) | Audit of the three reference projects and licences |
| [ROADMAP.md](ROADMAP.md), [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md) | |

## Licence

Apache-2.0, see [LICENSE](LICENSE). Third-party components are listed in
[docs/THIRD_PARTY.md](docs/THIRD_PARTY.md). Google ML Kit is free to use but is **not** open source.
