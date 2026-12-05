# Features

Legend: **Tested** = covered by tests that have passed. **Built** = compiles and passes lint, but no
test exercises it and nobody has tried it by hand. **Missing** = not implemented.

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
| MediaStore scan, content-trigger detection, periodic fallback | Tested on emulator (scan, duplicates, release-build detection). Reboot and delayed delivery not tested |
| Notification with Open (tap), Crop/edit, Make note, Share or Bubble | Built |
| Share-to-app and photo-picker import | Built |
| On-device OCR with long-image slicing, retry, stop | Tested on emulator (reading, bad file). Long-image slicing, retry, stop not tested |
| Automatic / Suggestion (default) / Manual note modes | Tested on emulator |
| Smart notes with checkboxes, source screenshots, links | Data rules tested; screens not |
| Watchlists: status, rating, notes, completion date, move, multiple lists | Status, sightings, delete and persistence tested; screens and other fields not |
| Gallery, grid size, sort, category filter, multi-select, favourites, recents | Built |
| Viewer with pinch zoom and swipe | Built |
| Collections with colour, icon, search | Membership tested; screens not |
| Floating bubble with drop zones | Built |
| Search (FTS4), tags, manual category | Text and tag search tested |
| Links screen with confirm-before-open | Built |
| Editor: crop, auto-crop, rotate, draw, highlight, arrow, line, box, oval, text, blur, pixelate, redact, cover sensitive text, undo/redo, saved projects | Redact, rotate, crop and project format tested; the rest built only |
| Resize/compress on export, stitch, collage, image-only PDF | Built |
| Similar-image finder | Built |
| Reminders with Done / In 1 hour | Built |
| JSON backup and merge restore | Round trip and rejection tested; file picker not |
| Light/dark/dynamic theme | Built |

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
