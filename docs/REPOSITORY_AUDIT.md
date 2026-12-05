# Reference repository audit (5 December 2026)

Method: shallow clones; licence files, build configuration, manifests, file inventory and selected
source files were read. This was a targeted review, not a line-by-line reading, and none of the
three projects was built or run.

| | SnapCrop | PixelScreenshots | Shots Studio |
|---|---|---|---|
| Commit | 863868b (2026-11-15) | 193838a (2026-10-10) | c88a3a1 (2026-10-24) |
| Licence | MIT (c) 2026 SysAdminDoc | GPL-3.0 | GPL-3.0 |
| Stack | Kotlin, Compose, Room, ML Kit | Kotlin, Compose | Flutter/Dart |
| Storage | Room/SQLite index | SharedPreferences JSON | Model objects serialised to JSON |
| OCR / AI | ML Kit family | none seen in files read | Tesseract; Gemini, Gemma and OpenAI-compatible providers |
| Detection | Foreground service + ContentObserver, boot receiver | ContentObserver in a service | File watcher + background service |
| Network | declares INTERNET | not declared | INTERNET; Sentry and PostHog dependencies |

## Feature comparison

| Feature | SnapCrop | PixelScreenshots | Shots Studio | SnapMind 0.1.0 |
|---|---|---|---|---|
| Image editor | extensive | no | no | basic set |
| Scroll / step capture | yes | no | no | no |
| Floating bubble, drop zones | floating service | yes | no | yes (optional) |
| Collections | yes | folders | yes, with AI auto-add | yes, manual |
| AI analysis | partial (ML Kit) | no | yes | rules only |
| Reminders | note reminders | no | yes | yes |
| Notes / watchlists from screenshots | no dedicated watchlist seen | no | no dedicated watchlist seen | yes |

## Observations that shaped SnapMind

* PixelScreenshots' filename test accepts names containing `img`, `snap`, `shot` or `capture`, which
  matches ordinary camera photos. SnapMind matches only screenshot folders and screenshot names.
* PixelScreenshots requests `MANAGE_EXTERNAL_STORAGE`. SnapMind does not.
* PixelScreenshots keeps its library in SharedPreferences. SnapMind uses Room with foreign keys.
* SnapCrop is large and mature; its editor goes far beyond what SnapMind 0.1.0 offers. Several of
  its source files exceed 3,000 lines.
* Shots Studio's richer analysis relies on a model provider; SnapMind's base level uses none.

## Licensing decision

**No source code, resources or assets were copied or adapted from any of the three.** All SnapMind
code was written for this project. Ideas taken at the feature level:

| Idea | Seen in |
|---|---|
| Edit studio, redaction, stitching, collage, preserving originals | SnapCrop |
| Floating bubble with circular folder drop targets | PixelScreenshots |
| OCR-searchable library, tags, collections, reminders | Shots Studio |

MIT code could be reused with its notice. GPL-3.0 code could only be reused by licensing the combined
work under GPL-3.0, and that would sit awkwardly with ML Kit, which is proprietary. SnapMind is
therefore Apache-2.0 with independent code. Anyone who later copies GPL code must revisit this.
