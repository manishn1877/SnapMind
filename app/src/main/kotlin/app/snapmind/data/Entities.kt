package app.snapmind.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

object OcrState {
    const val PENDING = 0
    const val DONE = 1
    const val FAILED = 2
}

@Entity(tableName = "screenshot", indices = [Index("uri", unique = true), Index("dateAdded"), Index("category"), Index("ocrState")])
data class Screenshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val displayName: String,
    val relativePath: String = "",
    val sourceApp: String? = null,
    val sourceUrl: String? = null,
    val sizeBytes: Long = 0,
    val dateAdded: Long,
    val width: Int = 0,
    val height: Int = 0,
    val imported: Boolean = false,
    val favorite: Boolean = false,
    val lastViewedAt: Long? = null,
    val category: String = "OTHER",
    val categoryManual: Boolean = false,
    val ocrState: Int = OcrState.PENDING,
    val ocrAttempts: Int = 0,
    val dHash: Long = 0,
    /** Removed from the library by the user; the file itself is untouched and is not re-indexed. */
    val hidden: Boolean = false,
    /** The file could not be found at the last scan. User data is kept in case it returns. */
    val missing: Boolean = false,
    /** Last processing failure, shown in the viewer and Settings. Cleared on success. */
    @ColumnInfo(defaultValue = "NULL") val ocrError: String? = null,
)

@Entity(tableName = "ocr_result", foreignKeys = [ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE)])
data class OcrResult(
    @PrimaryKey val screenshotId: Long,
    val text: String,
    /** JSON array of line boxes in 0..1 image coordinates. */
    val boxes: String,
    val processedAt: Long,
)

/** The user's fix of the recognised text. Kept apart from [OcrResult] so reading a screenshot again never undoes it. */
@Entity(tableName = "text_correction", foreignKeys = [ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE)])
data class TextCorrection(@PrimaryKey val screenshotId: Long, val text: String, val updatedAt: Long)

@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "search_doc")
data class SearchDoc(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val fileName: String,
    val body: String,
    val tags: String,
    val extra: String,
)

@Entity(tableName = "tag", indices = [Index("name", unique = true)])
data class Tag(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(
    tableName = "screenshot_tag", primaryKeys = ["screenshotId", "tagId"], indices = [Index("tagId")],
    foreignKeys = [
        ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Tag::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ScreenshotTag(val screenshotId: Long, val tagId: Long, val manual: Boolean)

@Entity(tableName = "collection", indices = [Index("name", unique = true)])
data class ShotCollection(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val color: Long, val emoji: String, val createdAt: Long)

@Entity(
    tableName = "collection_member", primaryKeys = ["collectionId", "screenshotId"], indices = [Index("screenshotId")],
    foreignKeys = [
        ForeignKey(entity = ShotCollection::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class CollectionMember(val collectionId: Long, val screenshotId: Long)

@Entity(tableName = "note", indices = [Index("dedupeKey")])
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val title: String,
    /** Text produced from OCR. Re-analysis may change it. */
    val generated: String,
    /** Text written by the user. Never changed by analysis. */
    val userText: String? = null,
    val dedupeKey: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    /** Set when moved to trash. The note is deleted for good after the trash period. */
    @ColumnInfo(defaultValue = "NULL") val trashedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val color: Int = 0,
    /** Where the note came from: USER, OCR, AI or IMPORTED. */
    @ColumnInfo(defaultValue = "'OCR'") val source: String = "OCR",
)

@Entity(tableName = "note_label", primaryKeys = ["noteId", "label"], indices = [Index("label")], foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)])
data class NoteLabel(val noteId: Long, val label: String)

@Entity(tableName = "note_item", indices = [Index("noteId")], foreignKeys = [ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)])
data class NoteItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val noteId: Long, val text: String, val checked: Boolean = false, val position: Int)

@Entity(
    tableName = "note_screenshot", primaryKeys = ["noteId", "screenshotId"], indices = [Index("screenshotId")],
    foreignKeys = [
        ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class NoteScreenshot(val noteId: Long, val screenshotId: Long)

@Entity(
    tableName = "link", indices = [Index(value = ["screenshotId", "dedupeKey"], unique = true), Index("dedupeKey")],
    foreignKeys = [ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE)],
)
data class Link(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val screenshotId: Long,
    val type: String,
    val value: String,
    val domain: String?,
    val dedupeKey: String,
    val userEdited: Boolean = false,
    /** Deleted by the user. Kept so that re-analysis does not bring it back. */
    val dismissed: Boolean = false,
)

/** One work (anime, film, book, ...). Its identity and progress exist once, however many lists hold it. */
@Entity(tableName = "media_title", indices = [Index(value = ["matchKey", "kind"], unique = true)])
data class MediaTitle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val matchKey: String,
    val kind: String,
    val status: String = "PLANNED",
    val rating: Int? = null,
    val notes: String = "",
    val completedAt: Long? = null,
    val createdAt: Long,
    val removed: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val year: Int? = null,
    @ColumnInfo(defaultValue = "''") val genre: String = "",
    @ColumnInfo(defaultValue = "''") val sourceLink: String = "",
    @ColumnInfo(defaultValue = "NULL") val startedAt: Long? = null,
    /** Where the entry came from: USER, OCR, AI or IMPORTED. */
    @ColumnInfo(defaultValue = "'OCR'") val source: String = "OCR",
    /** The user edited the entry, so re-analysis must not touch its fields. */
    @ColumnInfo(defaultValue = "0") val userEdited: Boolean = false,
)

/** A vocabulary word. Identity is the lower-cased word; progress is the user's alone. */
@Entity(tableName = "vocab", indices = [Index(value = ["matchKey"], unique = true), Index("status")])
data class Vocab(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val matchKey: String,
    val meaning: String,
    val explanation: String = "",
    val example: String = "",
    val context: String = "",
    val synonyms: String = "",
    val antonyms: String = "",
    val pronunciation: String = "",
    val partOfSpeech: String = "",
    val status: String = "NOT_LEARNED",
    val notes: String = "",
    val source: String = "USER",
    val userEdited: Boolean = false,
    val removed: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "vocab_screenshot", primaryKeys = ["vocabId", "screenshotId"], indices = [Index("screenshotId")],
    foreignKeys = [
        ForeignKey(entity = Vocab::class, parentColumns = ["id"], childColumns = ["vocabId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class VocabScreenshot(val vocabId: Long, val screenshotId: Long)

/** A link the user saved directly or that the links manager enriched; may relate to a screenshot and/or note. */
@Entity(
    tableName = "saved_link", indices = [Index(value = ["dedupeKey"], unique = true), Index("screenshotId"), Index("noteId")],
    foreignKeys = [
        ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = Note::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.SET_NULL),
    ],
)
data class SavedLink(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val dedupeKey: String,
    val title: String = "",
    val description: String = "",
    val domain: String = "",
    val category: String = "",
    val screenshotId: Long? = null,
    val noteId: Long? = null,
    val source: String = "USER",
    val createdAt: Long,
)

/** A category the user chose. Future processing of the same item respects it. */
@Entity(tableName = "correction")
data class CorrectionRow(@PrimaryKey val key: String, val category: String, val updatedAt: Long)

@Entity(tableName = "watchlist", indices = [Index("name", unique = true)])
data class Watchlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val kind: String)

@Entity(
    tableName = "watchlist_entry", primaryKeys = ["listId", "titleId"], indices = [Index("titleId")],
    foreignKeys = [
        ForeignKey(entity = Watchlist::class, parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MediaTitle::class, parentColumns = ["id"], childColumns = ["titleId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class WatchlistEntry(val listId: Long, val titleId: Long)

@Entity(
    tableName = "title_screenshot", primaryKeys = ["titleId", "screenshotId"], indices = [Index("screenshotId")],
    foreignKeys = [
        ForeignKey(entity = MediaTitle::class, parentColumns = ["id"], childColumns = ["titleId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TitleScreenshot(val titleId: Long, val screenshotId: Long)

object SuggestionType {
    const val TITLE = "TITLE"
    const val NOTE = "NOTE"
    const val VOCAB = "VOCAB"
    /** A proposed category for a screenshot whose classification was uncertain. */
    const val CATEGORY = "CATEGORY"
}

/** A proposal waiting for the user's decision. */
@Entity(
    tableName = "suggestion", indices = [Index(value = ["screenshotId", "type", "label"], unique = true)],
    foreignKeys = [ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE)],
)
data class Suggestion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val screenshotId: Long,
    val type: String,
    val label: String,
    /** Media kind or note kind. */
    val kind: String,
    val body: String = "",
    /** Newline separated checklist items for note proposals. */
    val items: String = "",
    val possibleTitleId: Long? = null,
    val dismissed: Boolean = false,
    @ColumnInfo(defaultValue = "0") val confidence: Double = 0.0,
    /** Why this is in the review queue (see ReviewReason), empty when it is an ordinary suggestion. */
    @ColumnInfo(defaultValue = "''") val reason: String = "",
)

@Entity(tableName = "reminder", indices = [Index("dueAt")])
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val screenshotId: Long? = null,
    val noteId: Long? = null,
    val titleId: Long? = null,
    val dueAt: Long,
    val done: Boolean = false,
)

@Entity(tableName = "edit_project", foreignKeys = [ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE)])
data class EditProject(@PrimaryKey val screenshotId: Long, val ops: String, val updatedAt: Long)
