package app.snapmind.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.snapmind.core.TitleNormalizer

@Database(
    entities = [
        Screenshot::class, OcrResult::class, SearchDoc::class, Tag::class, ScreenshotTag::class,
        ShotCollection::class, CollectionMember::class, Note::class, NoteItem::class, NoteScreenshot::class,
        Link::class, MediaTitle::class, Watchlist::class, WatchlistEntry::class, TitleScreenshot::class,
        Suggestion::class, Reminder::class, EditProject::class,
        TextCorrection::class, NoteLabel::class, Vocab::class, VocabScreenshot::class, SavedLink::class, CorrectionRow::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun shots(): ShotDao
    abstract fun organize(): OrganizeDao
    abstract fun notes(): NoteDao
    abstract fun links(): LinkDao
    abstract fun watch(): WatchDao
    abstract fun misc(): MiscDao
    abstract fun vocab(): VocabDao

    companion object {
        // Schema changes must add a Migration here. Destructive fallback is deliberately not enabled.
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "snapmind.db").addMigrations(*MIGRATIONS).build()
    }
}

/** 1 -> 2: additive only. Every existing row keeps its data; legacy statuses are renamed. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE screenshot ADD COLUMN ocrError TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE note ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE note ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE note ADD COLUMN trashedAt INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE note ADD COLUMN color INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE note ADD COLUMN source TEXT NOT NULL DEFAULT 'OCR'")
        db.execSQL("ALTER TABLE media_title ADD COLUMN year INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE media_title ADD COLUMN genre TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE media_title ADD COLUMN sourceLink TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE media_title ADD COLUMN startedAt INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE media_title ADD COLUMN source TEXT NOT NULL DEFAULT 'OCR'")
        db.execSQL("ALTER TABLE media_title ADD COLUMN userEdited INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE suggestion ADD COLUMN confidence REAL NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE suggestion ADD COLUMN reason TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE media_title SET status = 'PLANNED' WHERE status = 'UNWATCHED'")
        db.execSQL("UPDATE media_title SET status = 'COMPLETED' WHERE status = 'WATCHED'")
        // Anything the user touched in 0.1 (status, rating, notes) is protected from re-analysis.
        db.execSQL("UPDATE media_title SET userEdited = 1 WHERE status <> 'PLANNED' OR rating IS NOT NULL OR notes <> ''")
        db.execSQL("CREATE TABLE IF NOT EXISTS `note_label` (`noteId` INTEGER NOT NULL, `label` TEXT NOT NULL, PRIMARY KEY(`noteId`, `label`), FOREIGN KEY(`noteId`) REFERENCES `note`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_label_label` ON `note_label` (`label`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `vocab` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `word` TEXT NOT NULL, `matchKey` TEXT NOT NULL, `meaning` TEXT NOT NULL, `explanation` TEXT NOT NULL, `example` TEXT NOT NULL, `context` TEXT NOT NULL, `synonyms` TEXT NOT NULL, `antonyms` TEXT NOT NULL, `pronunciation` TEXT NOT NULL, `partOfSpeech` TEXT NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL, `source` TEXT NOT NULL, `userEdited` INTEGER NOT NULL, `removed` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_vocab_matchKey` ON `vocab` (`matchKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vocab_status` ON `vocab` (`status`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `vocab_screenshot` (`vocabId` INTEGER NOT NULL, `screenshotId` INTEGER NOT NULL, PRIMARY KEY(`vocabId`, `screenshotId`), FOREIGN KEY(`vocabId`) REFERENCES `vocab`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vocab_screenshot_screenshotId` ON `vocab_screenshot` (`screenshotId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `saved_link` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `dedupeKey` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `domain` TEXT NOT NULL, `category` TEXT NOT NULL, `screenshotId` INTEGER, `noteId` INTEGER, `source` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(`noteId`) REFERENCES `note`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_link_dedupeKey` ON `saved_link` (`dedupeKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_link_screenshotId` ON `saved_link` (`screenshotId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_link_noteId` ON `saved_link` (`noteId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `correction` (`key` TEXT NOT NULL, `category` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
    }
}

/** 2 -> 3: a table for text corrections, and title keys that keep the marks of non-Latin scripts. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `text_correction` (`screenshotId` INTEGER NOT NULL, `text` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`screenshotId`), FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.query("SELECT id, title, matchKey FROM media_title").use { c ->
            while (c.moveToNext()) {
                val key = TitleNormalizer.key(c.getString(1))
                // OR IGNORE: if another entry already has the new key, both rows are left exactly as they were.
                if (key != c.getString(2)) db.execSQL("UPDATE OR IGNORE media_title SET matchKey = ? WHERE id = ?", arrayOf<Any>(key, c.getLong(0)))
            }
        }
    }
}

val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
