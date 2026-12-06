# Tasks

## SnapMind 0.3.0
- [x] Strict auto-note policy and DateLabels (core unit tests)
- [~] Home and review removed, Gallery start screen with date groups, banners, add menu
- [~] Watch screenshots tucked into a Watch album (setting)
- [~] Watch lists auto-sorted by status; animations honour Reduce animations
- [~] CI restructured (emulator job after build job)
- [ ] Verified on a physical device


`[x]` implemented and covered by a passing test · `[~]` implemented and builds, not verified by a test · `[ ]` not done

## SnapMind 2.0
### Phase 1 audit
- [x] Existing data and features audited; migration keeps all rows (emulator migration test)
- [x] Found: debug-key signing differs per CI run (fixed by stable-key support); "no INTERNET" claim had to change for the updater
### Phase 2 UI
- [x] Launch and navigation test through Home, Watch, Vocabulary, Notes, Search, Gallery (emulator)
- [~] Smart Notes grid (adaptive columns), pin, labels, colours, archive, trash/undo, duplicate, multi-select, sort
- [~] Watch page tabs, title editor, vocabulary editor and flashcards, review queue, links manager, gallery filters
- [~] Accent colour, compact layout, reduced animation, loading placeholders, empty states
- [ ] Verified on several real screen sizes (only the CI emulator, 320x640 px, was used)
- [ ] Tablet two-pane layouts (grid adapts; no dedicated tablet layout)
### Phase 3 notes
- [x] Manual notes, pin/archive/trash/restore/purge, duplicate with items and labels, labels, backup round trip
### Phase 4 intelligence
- [x] Vocabulary detection with false-positive tests, confidence model, review reasons, remembered corrections (unit + emulator)
- [x] TV and new categories; entity kind correction
- [ ] Movie/anime lookup beyond the small offline list (no online database)
- [ ] Local AI model support (no model; the design leaves room, nothing ships)
### Phase 5-6 watch, vocabulary
- [x] Status model, never auto-complete, merge keeps progress, deleted words not revived
- [~] Source tracking shown in lists (You / OCR); full per-field tracking not done
### Phase 7 updates
- [x] Version comparison, APK choice, checksum parsing and SHA-256 (unit)
- [~] GitHub check, resumable download, verification, installer hand-off (not run against a real release on a phone)
- [~] Optional daily check (off by default)
- [ ] Stable signing key in CI: key generated and given to the owner; needs the 4 repository secrets
### Phase 8-9 release
- [x] CI green: unit tests, lint, debug and release APKs, emulator tests, smoke test
- [x] Docs updated
- [ ] Physical-device testing, battery and memory measurement

## Earlier (0.1.0)
Foundation, screenshot management, editor and release work as listed in the 0.1.0 release notes.
