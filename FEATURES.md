# Features

Legend: **Tested** = covered by tests that have passed. **Written** = code exists but has never been
compiled or run on Android. **Missing** = not implemented.

## Intelligence (core)
| Feature | State |
|---|---|
| Link, e-mail, phone, deep-link extraction, de-duplication, blocked schemes | Tested |
| Link warnings (http, IP, punycode, '@', shorteners) | Tested |
| Prices, dates, headings, list lines | Tested (prices, dates) |
| Rule-based categories and tags | Tested |
| Watch/read/play list detection, title cleaning, aliases | Tested |
| Duplicate title matching, sequel protection | Tested |
| Note drafts (shopping, programming, travel, payment, chat, general) | Tested (not every kind) |
| User text kept apart from generated text | Tested |
| Natural-phrase search parsing | Tested |
| Screenshot name/folder test, file-name sanitising | Tested |
| Image-hash grouping, border detection, stitch overlap maths, sensitive-text patterns | Tested |

## Android app
| Feature | State |
|---|---|
| MediaStore scan, content-trigger detection, periodic fallback | Written |
| Notification with Open (tap), Crop/edit, Make note, Share or Bubble | Written |
| Share-to-app and photo-picker import | Written |
| On-device OCR with long-image slicing, retry, stop | Written (instrumented test written) |
| Automatic / Suggestion (default) / Manual note modes | Written (instrumented tests written) |
| Smart notes with checkboxes, source screenshots, links | Written |
| Watchlists: status, rating, notes, completion date, move, multiple lists | Written |
| Gallery, grid size, sort, category filter, multi-select, favourites, recents | Written |
| Viewer with pinch zoom and swipe | Written |
| Collections with colour, icon, search | Written |
| Floating bubble with drop zones | Written |
| Search (FTS4), tags, manual category | Written |
| Links screen with confirm-before-open | Written |
| Editor: crop, auto-crop, rotate, draw, highlight, arrow, line, box, oval, text, blur, pixelate, redact, cover sensitive text, undo/redo, saved projects | Written |
| Resize/compress on export, stitch, collage, image-only PDF | Written |
| Similar-image finder | Written |
| Reminders with Done / In 1 hour | Written |
| JSON backup and merge restore | Written (instrumented test written) |
| Light/dark/dynamic theme | Written |

## Missing
Perspective correction, colour picker, image comparison, device mockups, searchable (OCR) PDF, batch
editing and renaming, scrolling capture, delayed capture, step guides, local AI models, semantic
search, cloud AI, non-Latin OCR, encryption at rest, desktop build, tablet-specific layouts,
paging for very large libraries, localisation.

## Narrower than requested
* Movies, anime and the rest share one `media_title` table with a kind, not separate tables.
* Product, location and similar fields are written into note text, not stored as structured fields.
* A notification can hold three actions, so "Save to collection" is reached by opening the screenshot
  (or through the bubble).
* Watch and reading reminders use the same reminder type as custom ones.
