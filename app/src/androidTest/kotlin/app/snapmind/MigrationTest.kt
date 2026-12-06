package app.snapmind

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.snapmind.data.AppDatabase
import app.snapmind.data.MIGRATION_1_2
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())

    @Test fun v1ToV2KeepsEveryRowAndRenamesStatuses() {
        helper.createDatabase("mig", 1).apply {
            execSQL("INSERT INTO screenshot (id, uri, displayName, relativePath, sizeBytes, dateAdded, width, height, imported, favorite, category, categoryManual, ocrState, ocrAttempts, dHash, hidden, missing) VALUES (1,'content://a','a.png','',10,1000,0,0,0,1,'OTHER',0,1,0,0,0,0)")
            execSQL("INSERT INTO note (id, kind, title, generated, userText, dedupeKey, createdAt, updatedAt) VALUES (1,'GENERAL','Keep me','gen','mine',NULL,5,6)")
            execSQL("INSERT INTO media_title (id, title, matchKey, kind, status, rating, notes, completedAt, createdAt, removed) VALUES (1,'Death Note','death note','ANIME','WATCHED',9,'great',77,1,0)")
            execSQL("INSERT INTO media_title (id, title, matchKey, kind, status, rating, notes, completedAt, createdAt, removed) VALUES (2,'Bleach','bleach','ANIME','UNWATCHED',NULL,'',NULL,1,0)")
            execSQL("INSERT INTO media_title (id, title, matchKey, kind, status, rating, notes, completedAt, createdAt, removed) VALUES (3,'Naruto','naruto','ANIME','WATCHING',NULL,'',NULL,1,0)")
            execSQL("INSERT INTO suggestion (id, screenshotId, type, label, kind, body, items, dismissed) VALUES (1,1,'TITLE','One Piece','ANIME','','',0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig", 2, true, MIGRATION_1_2)
        db.query("SELECT status, rating, notes, completedAt, userEdited, source FROM media_title ORDER BY id").use { c ->
            c.moveToFirst(); assertEquals("COMPLETED", c.getString(0)); assertEquals(9, c.getInt(1)); assertEquals("great", c.getString(2)); assertEquals(77L, c.getLong(3)); assertEquals(1, c.getInt(4))
            c.moveToNext(); assertEquals("PLANNED", c.getString(0)); assertEquals(0, c.getInt(4))
            c.moveToNext(); assertEquals("WATCHING", c.getString(0)); assertEquals(1, c.getInt(4))
        }
        db.query("SELECT title, userText, pinned, archived, trashedAt, source FROM note").use { c ->
            c.moveToFirst(); assertEquals("Keep me", c.getString(0)); assertEquals("mine", c.getString(1)); assertEquals(0, c.getInt(2)); assertEquals(0, c.getInt(3)); assertEquals(true, c.isNull(4)); assertEquals("OCR", c.getString(5))
        }
        db.query("SELECT favorite FROM screenshot WHERE id = 1").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.query("SELECT label, confidence, reason FROM suggestion").use { c -> c.moveToFirst(); assertEquals("One Piece", c.getString(0)); assertEquals("", c.getString(2)) }
        db.execSQL("INSERT INTO vocab (word, matchKey, meaning, explanation, example, context, synonyms, antonyms, pronunciation, partOfSpeech, status, notes, source, userEdited, removed, createdAt, updatedAt) VALUES ('a','a','b','','','','','','','','NOT_LEARNED','','USER',0,0,1,1)")
    }
}
