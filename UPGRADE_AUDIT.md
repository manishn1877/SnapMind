# Upgrade audit (1 January 2027, against v0.3.5)

Method: source review of the data, OCR, search, backup and core layers and the main screens; the pure
Kotlin tests run locally; Android build, lint and device tests run only in GitHub Actions. Nothing here
has been tried on a physical phone. Files not reviewed line by line: the editor, gallery grid, notes,
watchlist and vocabulary screens, floating bubble and updater.

## Defects found

| # | Priority | Defect | Status |
|---|---|---|---|
| 1 | High | Text was ordered by top edge only: two-column pages interleaved, table cells could swap | Fixed |
| 2 | High | De-duplication dropped repeated short values and lines of code such as `}` | Fixed |
| 3 | High | Hindi, Kannada and Tamil search words and titles were split or stripped of vowel signs; が matched か | Fixed |
| 4 | High | Only Latin script could be recognised | Partly: Devanagari, Chinese, Japanese, Korean added |
| 5 | High | Wrong or empty recognition could not be corrected or retried per screenshot | Fixed |
| 6 | Medium | Search removed words such as "completed" even when no film, book or game was mentioned | Fixed |
| 7 | Medium | Chinese and Japanese words inside a line were not findable | Fixed |
| 8 | Medium | Backup dropped the screenshot/note/title behind reminders and saved links | Fixed |
| 9 | Medium | Search and title matching load whole tables into memory; the gallery is not paged | Open |
| 10 | Low | `DATABASE.md`, README and OCR notes described version 0.1.0 | Partly: those three updated |
| 11 | Low | Schema `2.json` was never committed (`app/schemas/` holds only `1.json`) | Open |

## Feature inventory

"Tested" means an automated test exercises it; it does not mean it was tried on a phone.

| Feature | State |
|---|---|
| Screenshot detection, import, indexing | Implemented, tested |
| OCR: Latin | Implemented, tested |
| OCR: Devanagari, Chinese, Japanese, Korean | Added here; only Devanagari has a device test |
| OCR: Kannada, Tamil, Telugu | Missing. ML Kit has no model; needs Tesseract or PaddleOCR |
| Handwriting, mathematics | Missing |
| Reading view, correction, read-aloud, save passage | Added here; read-aloud untested |
| Highlighting passages | Missing |
| Categories, titles, notes (rules) | Implemented, tested; heuristic |
| AI models, embeddings, semantic search, question answering | Missing |
| Full-text and phrase search | Implemented, tested |
| Search history, suggestions, match reasons, visual search | Missing |
| Notes: pin, archive, trash, labels, checklists | Implemented, repository tested |
| Watchlists | Implemented, tested; no episode or season tracking |
| Vocabulary and flashcards | Partially implemented; no spaced repetition |
| Editor, stitching, collage, PDF | Implemented, lightly tested; no perspective correction or searchable PDF |
| Duplicate detection | Implemented (perceptual hash) |
| Reminders | Implemented; delivery untested |
| Backup and restore | Implemented, tested; not encrypted |
| Widgets, shortcuts, analytics, knowledge graph | Missing |
| Redesigned navigation and notes grid | Not started |

## Next, in dependency order

1. Paged queries (defect 9), before anything that adds more data per screenshot.
2. Encrypted backup (Android platform cryptography, password-derived key).
3. Kannada, Tamil, Telugu: compare Tesseract and PaddleOCR on real screenshots and APK size first.
4. Spaced repetition for vocabulary.
5. An on-device embedding model for semantic search, after choosing one by size and licence.
6. Visual redesign, once the screens it would reorganise are stable.

## Verification of this branch

[Actions run 53104391672](https://github.com/manishn1877/SnapMind/actions/runs/53104391672) on commit `aa91ebd`:
core tests, debug and release builds, lint, 40 emulator tests (Android 14, 0 failed) and the release smoke
test passed. The 80 core tests also pass locally. arm64 APK: 17.7 MB (v0.3.5: 15.3 MB). Not tested:
physical phone, TalkBack, font scaling, tablets, read-aloud, Chinese/Japanese/Korean recognition.

## 0.3.7 round

Found: releases 0.3.5 and 0.3.6 could not recognise text. AGP 9's R8 removed ML Kit's registrar constructors;
emulator tests ran only unshrunk builds and the smoke test did not wait for reading to finish. Fixed with keep
rules; the smoke test now fails if reading does not finish or a background job throws. Added twelve random-tap
runs on the release build. Still not verified: a physical phone and real social-media screenshots.

## 0.3.6 round

Added: comment-answer detection on the phone, topic tabs in Notes, two-sentence automatic notes, optional AI
reading with the user's key, less clutter in the gallery. Verified by 89 core tests, lint, and emulator tests
including a stand-in AI service. Not verified: a physical phone, real Instagram or YouTube screenshots, a real
AI service and key. Comment detection handles English questions only.
