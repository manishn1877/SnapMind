# 0.3.2 progress

| Milestone | Status |
|---|---|
| 1 Audit, security report, design notes | Done: docs/SECURITY-AUDIT.md, docs/PLAY-PROTECT.md, CI signing fingerprint |
| 2 Navigation, viewer, info panel | Navigation (Gallery, Discoveries, Notes, Search, More) with transitions, inbox badge, More screen, viewer action panel inside insets, expandable info panel: done. Shared-element transitions: not done. |
| 3 Smart Notes and New Note redesign | Done in 0.3.3: autosaving editor with optional sections (tested). Keep-style grid from 0.3.0. |
| 4 Discoveries | Inbox with four-way choice, drag onto a category, remembered choices, "Ask before adding" setting, add from selected text: done. Compact detail editor reuses the existing title editor. |
| 5 Image editor redesign | Done in 0.3.3: four tool groups, three-way save. Not covered by a UI test. |
| 6 OCR cleanup | Status bar, nav bar, tab bar filtering and de-duplication: done and unit tested. Skeleton/gist notes were done in 0.3.1. |
| 7 Security and Play Protect | Audit and report done; owner must add signing secrets. |
| 8 Regression | CI (unit, lint, emulator, release smoke) on a PR. Not run on a physical device. |

Next: Milestone 5 (image editor toolbar groups and save choices), then Milestone 3 (note editor).

## Still open after 0.3.4
* Shared-element transitions (Gallery to Viewer): not done. It needs the Viewer to be restructured around `SharedTransitionLayout`, which is a larger change than fits safely here.
* Manual Watchlist drag-to-reorder: dropped on purpose. Watch lists now order themselves by status, so a manual order would fight the automatic one. Dragging cards in the Discoveries inbox exists.
* The editor's Create group points to the Gallery selection bar (Stitch, Collage, PDF).
* Dependency vulnerability scan: Dependabot is configured; its first results appear on GitHub.
* Physical-device, TalkBack, font-scale and small-screen testing.
* Screens captured on the emulator are attached to each CI run (artifact `device-reports`, folder `ui-shots`).
