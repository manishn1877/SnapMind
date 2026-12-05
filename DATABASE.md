# Database

Room over SQLite, schema version 1.

| Table | Holds |
|---|---|
| screenshot | URI (unique), metadata, category, favourite, OCR state, image hash, hidden/missing |
| ocr_result | original recognised text and line boxes |
| search_doc | FTS4 index: file name, text, tags, category/source |
| tag, screenshot_tag | automatic and manual tags |
| collection, collection_member | user collections |
| note, note_item, note_screenshot | notes, checkboxes, many-to-many sources |
| link | extracted links, unique per screenshot |
| media_title | one row per work (title key + kind), status, rating, notes, completion |
| watchlist, watchlist_entry | lists; a title can be in several |
| title_screenshot | sightings |
| suggestion | proposals awaiting approval |
| reminder, edit_project | |

Requested entities mapped differently: ScreenshotMetadata is columns on `screenshot`; Category and
WatchStatus are enums; Movie and Anime are `media_title.kind`; UserPreference is SharedPreferences;
ProcessingJob is WorkManager plus OCR state.

Rules: status changes only from user actions; re-reading never replaces `note.userText`; removed
titles and deleted links are remembered so analysis does not silently restore them; rebuilding the
search index does not touch relationships.

## Migrations
There is only version 1, so there are no migrations to test yet. Destructive fallback is not enabled:
a schema change without a `Migration` fails loudly instead of erasing data. Commit exported schemas
and add a `MigrationTestHelper` test with version 2.

## Backup
JSON with a format marker and version, 30 MB limit, restored in one transaction. Screenshots are
matched by file name and size. Images, OCR text, edit projects and settings are not included, and
reminders lose their link to a screenshot or note. Existing progress is never overwritten.
