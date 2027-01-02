package app.snapmind.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class CollectionSummary(val id: Long, val name: String, val color: Long, val emoji: String, val count: Int)

@Dao
interface ShotDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(s: Screenshot): Long
    @Update suspend fun update(s: Screenshot)
    @Query("SELECT * FROM screenshot WHERE id = :id") suspend fun get(id: Long): Screenshot?
    @Query("SELECT * FROM screenshot WHERE id = :id") fun observe(id: Long): Flow<Screenshot?>
    @Query("SELECT * FROM screenshot WHERE uri = :uri") suspend fun byUri(uri: String): Screenshot?
    @Query("SELECT * FROM screenshot") suspend fun all(): List<Screenshot>
    @Query("SELECT * FROM screenshot WHERE hidden = 0 AND missing = 0 ORDER BY dateAdded DESC") fun visible(): Flow<List<Screenshot>>
    @Query("SELECT * FROM screenshot WHERE hidden = 0 AND missing = 0 AND lastViewedAt IS NOT NULL ORDER BY lastViewedAt DESC LIMIT 12") fun recentlyViewed(): Flow<List<Screenshot>>
    @Query("SELECT * FROM screenshot WHERE hidden = 0 AND missing = 0 AND imported = 1 ORDER BY dateAdded DESC LIMIT 12") fun recentlyImported(): Flow<List<Screenshot>>
    @Query("SELECT * FROM screenshot WHERE ocrState = 0 AND hidden = 0 AND missing = 0 ORDER BY dateAdded DESC LIMIT :limit") suspend fun pending(limit: Int): List<Screenshot>
    @Query("SELECT COUNT(*) FROM screenshot WHERE ocrState = :state AND hidden = 0 AND missing = 0") fun countByState(state: Int): Flow<Int>
    @Query("UPDATE screenshot SET ocrState = 0, ocrAttempts = 0 WHERE ocrState = :state") suspend fun requeue(state: Int)
    @Query("UPDATE screenshot SET favorite = :value WHERE id IN (:ids)") suspend fun setFavorite(ids: List<Long>, value: Boolean)
    @Query("UPDATE screenshot SET hidden = 1 WHERE id IN (:ids)") suspend fun hide(ids: List<Long>)
    @Query("UPDATE screenshot SET hidden = 0 WHERE hidden = 1") suspend fun unhideAll()
    @Query("UPDATE screenshot SET missing = :missing WHERE id = :id") suspend fun setMissing(id: Long, missing: Boolean)
    @Query("UPDATE screenshot SET lastViewedAt = :at WHERE id = :id") suspend fun viewed(id: Long, at: Long)

    @Query(
        """SELECT * FROM screenshot WHERE hidden = 0 AND missing = 0
           AND (:category IS NULL OR category = :category)
           AND dateAdded >= :from AND dateAdded < :to
           AND (:favorites = 0 OR favorite = 1)
           ORDER BY dateAdded DESC LIMIT 500""",
    )
    suspend fun filter(category: String?, from: Long, to: Long, favorites: Boolean): List<Screenshot>

    @Query(
        """SELECT screenshot.* FROM screenshot JOIN search_doc ON search_doc.rowid = screenshot.id
           WHERE search_doc MATCH :match AND screenshot.hidden = 0 AND screenshot.missing = 0
           AND (:category IS NULL OR screenshot.category = :category)
           AND screenshot.dateAdded >= :from AND screenshot.dateAdded < :to
           AND (:favorites = 0 OR screenshot.favorite = 1)
           ORDER BY screenshot.dateAdded DESC LIMIT 500""",
    )
    suspend fun search(match: String, category: String?, from: Long, to: Long, favorites: Boolean): List<Screenshot>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putOcr(r: OcrResult)
    @Query("SELECT * FROM ocr_result WHERE screenshotId = :id") suspend fun ocr(id: Long): OcrResult?
    @Query("SELECT * FROM ocr_result WHERE screenshotId = :id") fun observeOcr(id: Long): Flow<OcrResult?>
    @Query("SELECT * FROM ocr_result") fun observeAllOcr(): Flow<List<OcrResult>>
    @Query("DELETE FROM ocr_result") suspend fun clearOcr()
    @Query("DELETE FROM search_doc WHERE rowid = :id") suspend fun deleteDoc(id: Long)
    @Query("DELETE FROM search_doc") suspend fun clearDocs()
    @Insert suspend fun insertDoc(d: SearchDoc)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCorrectedText(c: TextCorrection)
    @Query("SELECT * FROM text_correction WHERE screenshotId = :id") suspend fun correction(id: Long): TextCorrection?
    @Query("SELECT * FROM text_correction WHERE screenshotId = :id") fun observeCorrection(id: Long): Flow<TextCorrection?>
    @Query("SELECT * FROM text_correction") suspend fun textCorrections(): List<TextCorrection>
    @Query("DELETE FROM text_correction WHERE screenshotId = :id") suspend fun deleteCorrectedText(id: Long)
    @Query("UPDATE screenshot SET ocrState = 0, ocrAttempts = 0, ocrError = NULL WHERE id = :id") suspend fun requeueOne(id: Long)

    /** Substring search, for scripts the full-text index cannot split into words. Unused arguments are empty. */
    @Query(
        """SELECT screenshot.* FROM screenshot JOIN search_doc ON search_doc.rowid = screenshot.id
           WHERE screenshot.hidden = 0 AND screenshot.missing = 0
           AND (search_doc.body || ' ' || search_doc.tags || ' ' || search_doc.fileName) LIKE '%' || :a || '%'
           AND (search_doc.body || ' ' || search_doc.tags || ' ' || search_doc.fileName) LIKE '%' || :b || '%'
           AND (search_doc.body || ' ' || search_doc.tags || ' ' || search_doc.fileName) LIKE '%' || :c || '%'
           AND (:category IS NULL OR screenshot.category = :category)
           AND screenshot.dateAdded >= :from AND screenshot.dateAdded < :to
           AND (:favorites = 0 OR screenshot.favorite = 1)
           ORDER BY screenshot.dateAdded DESC LIMIT 500""",
    )
    suspend fun searchSubstring(a: String, b: String, c: String, category: String?, from: Long, to: Long, favorites: Boolean): List<Screenshot>

    @Query("SELECT * FROM edit_project WHERE screenshotId = :id") suspend fun project(id: Long): EditProject?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProject(p: EditProject)
}

@Dao
interface OrganizeDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTag(t: Tag): Long
    @Query("SELECT id FROM tag WHERE name = :name") suspend fun tagId(name: String): Long?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun tag(st: ScreenshotTag)
    @Query("DELETE FROM screenshot_tag WHERE screenshotId = :shot AND manual = 0") suspend fun clearAutoTags(shot: Long)
    @Query("DELETE FROM screenshot_tag WHERE screenshotId = :shot AND tagId = :tag") suspend fun untag(shot: Long, tag: Long)
    @Query("SELECT tag.* FROM tag JOIN screenshot_tag ON tag.id = screenshot_tag.tagId WHERE screenshotId = :shot ORDER BY name") suspend fun tagsOf(shot: Long): List<Tag>
    @Query("SELECT tag.* FROM tag JOIN screenshot_tag ON tag.id = screenshot_tag.tagId WHERE screenshotId = :shot ORDER BY name") fun observeTags(shot: Long): Flow<List<Tag>>
    @Query("SELECT * FROM screenshot_tag WHERE manual = 1") suspend fun manualTags(): List<ScreenshotTag>
    @Query("SELECT * FROM tag") suspend fun allTags(): List<Tag>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCollection(c: ShotCollection): Long
    @Update(onConflict = OnConflictStrategy.IGNORE) suspend fun updateCollection(c: ShotCollection): Int
    @Delete suspend fun deleteCollection(c: ShotCollection)
    @Query("SELECT * FROM collection ORDER BY name") suspend fun collections(): List<ShotCollection>
    @Query(
        """SELECT collection.id, name, color, emoji, COUNT(screenshot.id) AS count FROM collection
           LEFT JOIN collection_member ON collection.id = collectionId
           LEFT JOIN screenshot ON screenshot.id = screenshotId AND hidden = 0 AND missing = 0
           GROUP BY collection.id ORDER BY name""",
    )
    fun collectionSummaries(): Flow<List<CollectionSummary>>
    @Query("SELECT * FROM collection WHERE id = :id") fun observeCollection(id: Long): Flow<ShotCollection?>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addMember(m: CollectionMember)
    @Query("DELETE FROM collection_member WHERE collectionId = :c AND screenshotId IN (:shots)") suspend fun removeMembers(c: Long, shots: List<Long>)
    @Query("SELECT * FROM collection_member") suspend fun members(): List<CollectionMember>
    @Query("SELECT screenshot.* FROM screenshot JOIN collection_member ON screenshot.id = screenshotId WHERE collectionId = :c AND hidden = 0 AND missing = 0 ORDER BY dateAdded DESC") fun inCollection(c: Long): Flow<List<Screenshot>>
}

@Dao
interface NoteDao {
    @Insert suspend fun insert(n: Note): Long
    @Update suspend fun update(n: Note)
    @Delete suspend fun delete(n: Note)
    @Query("SELECT * FROM note WHERE trashedAt IS NULL ORDER BY pinned DESC, updatedAt DESC") fun observeAll(): Flow<List<Note>>
    @Query("SELECT * FROM note WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC") fun observeTrashed(): Flow<List<Note>>
    @Query("DELETE FROM note WHERE trashedAt IS NOT NULL AND trashedAt < :before") suspend fun purgeTrash(before: Long)
    @Query("DELETE FROM note WHERE trashedAt IS NOT NULL") suspend fun emptyTrash()
    @Query("SELECT * FROM note_label") fun observeLabels(): Flow<List<NoteLabel>>
    @Query("SELECT * FROM note_label") suspend fun labels(): List<NoteLabel>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addLabel(l: NoteLabel)
    @Query("DELETE FROM note_label WHERE noteId = :note AND label = :label") suspend fun removeLabel(note: Long, label: String)
    @Query("DELETE FROM note_label WHERE noteId = :note") suspend fun clearLabels(note: Long)
    @Query("UPDATE note_label SET label = :newName WHERE label = :oldName") suspend fun renameLabel(oldName: String, newName: String)
    @Query("SELECT * FROM note") suspend fun all(): List<Note>
    @Query("SELECT * FROM note WHERE id = :id") fun observe(id: Long): Flow<Note?>
    @Query("SELECT * FROM note WHERE id = :id") suspend fun get(id: Long): Note?
    @Query("SELECT * FROM note WHERE dedupeKey = :key LIMIT 1") suspend fun byKey(key: String): Note?
    @Query("SELECT note.* FROM note JOIN note_screenshot ON note.id = noteId WHERE screenshotId = :shot AND kind = :kind LIMIT 1") suspend fun forScreenshot(shot: Long, kind: String): Note?
    @Query("SELECT note.* FROM note JOIN note_screenshot ON note.id = noteId WHERE screenshotId = :shot") fun observeForScreenshot(shot: Long): Flow<List<Note>>
    @Query("SELECT * FROM note WHERE trashedAt IS NULL AND (title LIKE '%' || :q || '%' OR generated LIKE '%' || :q || '%' OR userText LIKE '%' || :q || '%') ORDER BY updatedAt DESC LIMIT 50") suspend fun search(q: String): List<Note>

    @Insert suspend fun insertItem(i: NoteItem): Long
    @Update suspend fun updateItem(i: NoteItem)
    @Delete suspend fun deleteItem(i: NoteItem)
    @Query("SELECT * FROM note_item ORDER BY position, id") fun observeAllItems(): Flow<List<NoteItem>>
    @Query("SELECT * FROM note_item WHERE noteId = :note ORDER BY position, id") fun observeItems(note: Long): Flow<List<NoteItem>>
    @Query("SELECT * FROM note_item WHERE noteId = :note ORDER BY position, id") suspend fun items(note: Long): List<NoteItem>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun attach(ns: NoteScreenshot)
    @Query("SELECT * FROM note_screenshot") suspend fun attachments(): List<NoteScreenshot>
    @Query("SELECT screenshot.* FROM screenshot JOIN note_screenshot ON screenshot.id = screenshotId WHERE noteId = :note ORDER BY dateAdded DESC") fun sources(note: Long): Flow<List<Screenshot>>
}

@Dao
interface LinkDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(l: Link): Long
    @Update(onConflict = OnConflictStrategy.IGNORE) suspend fun update(l: Link): Int
    @Query("SELECT * FROM link WHERE dismissed = 0 ORDER BY id DESC") fun observeAll(): Flow<List<Link>>
    @Query("SELECT * FROM link") suspend fun all(): List<Link>
    @Query("SELECT * FROM link WHERE screenshotId = :shot AND dismissed = 0") fun forScreenshot(shot: Long): Flow<List<Link>>
    @Query("SELECT link.* FROM link JOIN note_screenshot ON link.screenshotId = note_screenshot.screenshotId WHERE noteId = :note AND dismissed = 0 GROUP BY dedupeKey") fun forNote(note: Long): Flow<List<Link>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertSaved(l: SavedLink): Long
    @Update(onConflict = OnConflictStrategy.IGNORE) suspend fun updateSaved(l: SavedLink): Int
    @Delete suspend fun deleteSaved(l: SavedLink)
    @Query("SELECT * FROM saved_link ORDER BY createdAt DESC") fun observeSaved(): Flow<List<SavedLink>>
    @Query("SELECT * FROM saved_link") suspend fun savedAll(): List<SavedLink>
    @Query("SELECT * FROM saved_link WHERE dedupeKey = :key") suspend fun savedByKey(key: String): SavedLink?
    @Query("SELECT * FROM link WHERE dismissed = 0 AND value LIKE '%' || :q || '%' GROUP BY dedupeKey LIMIT 50") suspend fun search(q: String): List<Link>
}

@Dao
interface WatchDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTitle(t: MediaTitle): Long
    @Update(onConflict = OnConflictStrategy.IGNORE) suspend fun updateTitle(t: MediaTitle): Int
    @Query("SELECT * FROM media_title WHERE id = :id") suspend fun get(id: Long): MediaTitle?
    @Query("SELECT * FROM media_title") suspend fun all(): List<MediaTitle>
    @Query("SELECT * FROM media_title WHERE removed = 0 ORDER BY title COLLATE NOCASE") fun observeAll(): Flow<List<MediaTitle>>
    @Query("SELECT media_title.* FROM media_title JOIN title_screenshot ON media_title.id = titleId WHERE screenshotId = :shot AND removed = 0") fun forScreenshot(shot: Long): Flow<List<MediaTitle>>
    @Query("SELECT screenshot.* FROM screenshot JOIN title_screenshot ON screenshot.id = screenshotId WHERE titleId = :title ORDER BY dateAdded DESC") fun sources(title: Long): Flow<List<Screenshot>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun attach(ts: TitleScreenshot)
    @Query("SELECT * FROM title_screenshot") suspend fun attachments(): List<TitleScreenshot>
    @Query("SELECT * FROM title_screenshot") fun observeAttachments(): Flow<List<TitleScreenshot>>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertList(l: Watchlist): Long
    @Query("SELECT * FROM watchlist WHERE name = :name") suspend fun list(name: String): Watchlist?
    @Query("SELECT * FROM watchlist ORDER BY name") fun observeLists(): Flow<List<Watchlist>>
    @Query("SELECT * FROM watchlist") suspend fun lists(): List<Watchlist>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addEntry(e: WatchlistEntry)
    @Query("DELETE FROM watchlist_entry WHERE titleId = :title") suspend fun removeEntries(title: Long)
    @Query("DELETE FROM watchlist_entry WHERE titleId = :title AND listId = :list") suspend fun removeEntry(list: Long, title: Long)
    @Query("SELECT * FROM watchlist_entry") fun observeEntries(): Flow<List<WatchlistEntry>>
    @Query("SELECT * FROM watchlist_entry") suspend fun entries(): List<WatchlistEntry>
}

@Dao
interface MiscDao {
    @Query("SELECT * FROM correction") suspend fun corrections(): List<CorrectionRow>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCorrection(c: CorrectionRow)
    @Query("DELETE FROM correction WHERE `key` = :key") suspend fun deleteCorrection(key: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun suggest(s: Suggestion): Long
    @Update suspend fun update(s: Suggestion)
    @Query("SELECT * FROM suggestion WHERE dismissed = 0 ORDER BY id DESC") fun suggestions(): Flow<List<Suggestion>>
    @Query("DELETE FROM suggestion WHERE id = :id") suspend fun deleteSuggestion(id: Long)
    @Query("DELETE FROM suggestion") suspend fun clearSuggestions()

    @Insert suspend fun insert(r: Reminder): Long
    @Update suspend fun update(r: Reminder)
    @Delete suspend fun delete(r: Reminder)
    @Query("SELECT * FROM reminder WHERE id = :id") suspend fun reminder(id: Long): Reminder?
    @Query("SELECT * FROM reminder ORDER BY done, dueAt") fun reminders(): Flow<List<Reminder>>
    @Query("SELECT * FROM reminder") suspend fun allReminders(): List<Reminder>
}

@Dao
interface VocabDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(v: Vocab): Long
    @Update(onConflict = OnConflictStrategy.IGNORE) suspend fun update(v: Vocab): Int
    @Query("SELECT * FROM vocab WHERE id = :id") suspend fun get(id: Long): Vocab?
    @Query("SELECT * FROM vocab WHERE matchKey = :key") suspend fun byKey(key: String): Vocab?
    @Query("SELECT * FROM vocab") suspend fun all(): List<Vocab>
    @Query("SELECT * FROM vocab WHERE removed = 0 ORDER BY word COLLATE NOCASE") fun observeAll(): Flow<List<Vocab>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun attach(v: VocabScreenshot)
    @Query("SELECT * FROM vocab_screenshot") suspend fun attachments(): List<VocabScreenshot>
    @Query("SELECT screenshot.* FROM screenshot JOIN vocab_screenshot ON screenshot.id = screenshotId WHERE vocabId = :vocab ORDER BY dateAdded DESC") fun sources(vocab: Long): Flow<List<Screenshot>>
    @Query("SELECT vocab.* FROM vocab JOIN vocab_screenshot ON vocab.id = vocabId WHERE screenshotId = :shot AND removed = 0") fun forScreenshot(shot: Long): Flow<List<Vocab>>
}
