package app.snapmind

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.snapmind.core.MediaKind
import app.snapmind.core.SearchQueryParser
import app.snapmind.core.WatchStatus
import app.snapmind.data.AppDatabase
import app.snapmind.data.Backup
import app.snapmind.data.CollectionMember
import app.snapmind.data.ShotCollection
import app.snapmind.data.NoteMode
import app.snapmind.data.OcrState
import app.snapmind.data.Repository
import app.snapmind.data.Screenshot
import app.snapmind.data.SuggestionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private val anime = "Attack on Titan\nDeath Note\nDemon Slayer"

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = Repository(db)
    }

    @After fun close() = db.close()

    private suspend fun shot(n: Int) = repo.shots.insert(
        Screenshot(uri = "content://test/$n", displayName = "Screenshot_$n.png", sizeBytes = n.toLong(), dateAdded = 1000L * n),
    )

    private suspend fun read(id: Long, text: String, mode: NoteMode = NoteMode.AUTOMATIC) = repo.ingest(id, text, "[]", 1, mode)

    @Test fun fiveScreenshotsGiveOneEntryEachAndKeepProgress() = runBlocking {
        read(shot(1), anime)
        val note = repo.watch.all().single { it.title == "Death Note" }
        assertEquals("UNWATCHED", note.status)
        repo.setStatus(note.id, WatchStatus.WATCHED)
        for (n in 2..5) read(shot(n), anime)
        assertEquals(3, repo.watch.all().size)
        assertEquals("WATCHED", repo.watch.get(note.id)!!.status)
        assertEquals(5, repo.watch.attachments().count { it.titleId == note.id })
    }

    @Test fun suggestionModeAddsNothingUntilApproved() = runBlocking {
        read(shot(1), anime, NoteMode.SUGGESTION)
        assertTrue(repo.watch.all().isEmpty())
        val proposed = repo.misc.suggestions().first()
        assertEquals(3, proposed.count { it.type == SuggestionType.TITLE })
        repo.accept(proposed.first())
        assertEquals(1, repo.watch.all().size)
    }

    @Test fun manualModeOnlyIndexes() = runBlocking {
        val id = shot(1)
        read(id, anime, NoteMode.MANUAL)
        assertTrue(repo.watch.all().isEmpty())
        assertEquals(OcrState.DONE, repo.shots.get(id)!!.ocrState)
        repo.generateNow(id)
        assertEquals(3, repo.watch.all().size)
    }

    @Test fun deletedTitleIsNotSilentlyReAdded() = runBlocking {
        read(shot(1), anime)
        repo.removeTitle(repo.watch.all().single { it.title == "Death Note" }.id)
        read(shot(2), anime)
        assertTrue(repo.watch.all().single { it.title == "Death Note" }.removed)
        assertTrue(repo.misc.suggestions().first().any { it.label == "Death Note" })
    }

    @Test fun userTextAndTicksSurviveReprocessing() = runBlocking {
        val id = shot(1)
        val text = "Packing list for the weekend\n- tent\n- torch"
        read(id, text)
        val note = repo.notes.all().single()
        repo.editNote(note.id, note.title, "my own words")
        val item = repo.notes.items(note.id).first()
        repo.notes.updateItem(item.copy(checked = true))
        read(id, "$text\n- stove")
        val after = repo.notes.all().single()
        assertEquals("my own words", after.userText)
        assertTrue(after.generated.contains("stove"))
        assertEquals(3, repo.notes.items(note.id).size)
        assertTrue(repo.notes.items(note.id).first { it.id == item.id }.checked)
    }

    @Test fun fullTextSearchAndLinks() = runBlocking {
        read(shot(1), "NullPointerException in Java\npublic static void main\nsee https://example.com/help")
        read(shot(2), "Grocery receipt for apples")
        val found = repo.search(SearchQueryParser.parse("programming screenshots about java", 10_000_000))
        assertEquals(1, found.screenshots.size)
        assertEquals("https://example.com/help", repo.links.all().single().value)
        read(1, "see https://example.com/help")
        assertEquals(1, repo.links.all().size)
    }

    @Test fun tagsAndClearingOcr() = runBlocking {
        val id = shot(1)
        read(id, "Invoice for the quarterly payment")
        repo.addTag(id, "Keep")
        assertEquals(1, repo.search(SearchQueryParser.parse("keep", 10_000)).screenshots.size)
        repo.clearOcrCache()
        assertTrue(repo.search(SearchQueryParser.parse("quarterly", 10_000)).screenshots.isEmpty())
        assertEquals(1, repo.search(SearchQueryParser.parse("keep", 10_000)).screenshots.size)
    }

    @Test fun collectionsHoldScreenshotsWithoutOwningThem() = runBlocking {
        val id = shot(1)
        val folder = repo.organize.insertCollection(ShotCollection(name = "Trips", color = 0, emoji = "x", createdAt = 1))
        repo.organize.addMember(CollectionMember(folder, id))
        repo.organize.addMember(CollectionMember(folder, id))
        assertEquals(1, repo.organize.collectionSummaries().first().single().count)
        repo.organize.deleteCollection(repo.organize.collections().single())
        assertTrue(repo.organize.members().isEmpty())
        assertEquals(id, repo.shots.get(id)!!.id)
    }

    @Test fun backupRoundTripNeverLowersProgress() = runBlocking {
        read(shot(1), anime)
        val title = repo.createTitle("Interstellar", MediaKind.MOVIE)
        repo.setStatus(title, WatchStatus.WATCHED)
        val json = Backup(repo).export()
        db.clearAllTables()
        shot(1)
        repo.createTitle("Interstellar", MediaKind.MOVIE)
        Backup(repo).restore(json)
        assertEquals(4, repo.watch.all().size)
        assertEquals("WATCHED", repo.watch.all().single { it.title == "Interstellar" }.status)
        repo.setStatus(repo.watch.all().single { it.title == "Death Note" }.id, WatchStatus.DROPPED)
        Backup(repo).restore(json)
        assertEquals("DROPPED", repo.watch.all().single { it.title == "Death Note" }.status)
    }

    @Test(expected = IllegalArgumentException::class)
    fun foreignFileIsRejected(): Unit = runBlocking { Backup(repo).restore("{\"format\":\"other\"}"); Unit }

    @Test fun dataSurvivesReopening() = runBlocking {
        context.deleteDatabase("reopen.db")
        fun disk() = Room.databaseBuilder(context, AppDatabase::class.java, "reopen.db").build()
        val first = disk()
        val writer = Repository(first)
        writer.setStatus(writer.createTitle("Dune", MediaKind.MOVIE), WatchStatus.WATCHING)
        first.close()
        val second = disk()
        assertEquals("Dune", second.watch().all().single().title)
        assertEquals("WATCHING", second.watch().all().single().status)
        second.close()
    }
}
