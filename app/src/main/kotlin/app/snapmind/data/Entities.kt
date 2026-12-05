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
)

@Entity(tableName = "ocr_result", foreignKeys = [ForeignKey(entity = Screenshot::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE)])
data class OcrResult(
    @PrimaryKey val screenshotId: Long,
    val text: String,
    /** JSON array of line boxes in 0..1 image coordinates. */
    val boxes: String,
    val processedAt: Long,
)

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
)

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
    val status: String = "UNWATCHED",
    val rating: Int? = null,
    val notes: String = "",
    val completedAt: Long? = null,
    val createdAt: Long,
    val removed: Boolean = false,
)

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
