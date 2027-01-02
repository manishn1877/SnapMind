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
        assertEquals("PLANNED", note.status)
        repo.setStatus(note.id, WatchStatus.COMPLETED)
        for (n in 2..5) read(shot(n), anime)
        assertEquals(3, repo.watch.all().size)
        assertEquals("COMPLETED", repo.watch.get(note.id)!!.status)
        assertEquals(5, repo.watch.attachments().count { it.titleId == note.id })
    }

    @Test fun clearScreenshotMakesShortNoteAndChatDoesNot() = runBlocking {
        val article = "Best pasta recipes in Rome\nCarbonara uses guanciale and pecorino\nAmatriciana needs tomatoes and chilli\nCacio e pepe is just cheese and pepper"
        read(shot(1), article)
        val notes = repo.notes.all()
        assertEquals(1, notes.size)
        assertTrue(notes.single().generated.length < 400)
        read(shot(2), "WhatsApp\ntyping...\nType a message\nlast seen today\nok see you at 5 then")
        assertEquals(1, repo.notes.all().size)
    }

    @Test fun fillNotesBackfillsOldScreenshots() = runBlocking {
        val id = shot(1)
        read(id, "Best pasta recipes in Rome\nCarbonara uses guanciale and pecorino\nAmatriciana needs tomatoes and chilli", NoteMode.MANUAL)
        assertTrue(repo.notes.all().isEmpty())
        assertEquals(1, repo.fillNotes())
        assertEquals(0, repo.fillNotes())
        assertEquals(1, repo.notes.all().size)
    }

    @Test fun askFirstSendsTitlesToDiscoveriesAndChoiceIsRemembered() = runBlocking {
        repo.ingest(shot(1), anime, "[]", 1, NoteMode.AUTOMATIC, askFirst = true)
        assertTrue(repo.watch.all().isEmpty())
        val inbox = repo.discoveries().first()
        assertEquals(setOf("Attack on Titan", "Death Note", "Demon Slayer"), inbox.map { it.label }.toSet())
        val d = inbox.single { it.label == "Death Note" }
        repo.chooseDiscovery(d.id, app.snapmind.data.DiscoveryChoice.TV)
        assertEquals("TV", repo.watch.all().single { it.title == "Death Note" }.kind)
        assertEquals(2, repo.discoveries().first().size)
        // The same title appearing again is filed the way the user chose.
        repo.ingest(shot(2), "Death Note", "[]", 2, NoteMode.AUTOMATIC)
        assertEquals("TV", repo.watch.all().single { it.title == "Death Note" }.kind)
    }

    @Test fun vocabularyChoiceNeedsMeaning() = runBlocking {
        repo.ingest(shot(1), anime, "[]", 1, NoteMode.AUTOMATIC, askFirst = true)
        val d = repo.discoveries().first().first()
        assertEquals("A word needs a meaning", repo.chooseDiscovery(d.id, app.snapmind.data.DiscoveryChoice.WORD))
        repo.chooseDiscovery(d.id, app.snapmind.data.DiscoveryChoice.WORD, "a thing")
        assertEquals(1, repo.vocab.all().size)
    }

    @Test fun statusBarTextIsNotStored() = runBlocking {
        val id = shot(1)
        val boxes = """[{"t":"9:41","l":0.05,"y":0.01,"r":0.15,"b":0.03},{"t":"Pasta recipes in Rome","l":0.1,"y":0.2,"r":0.7,"b":0.23}]"""
        repo.ingest(id, "9:41\nPasta recipes in Rome", boxes, 1, NoteMode.MANUAL)
        assertEquals("Pasta recipes in Rome", repo.shots.ocr(id)!!.text)
    }

    @Test fun autosaveCreatesOnceThenUpdatesAndKeepsTicks() = runBlocking {
        val id = repo.autosaveNote(null, "Trip", "", app.snapmind.core.NoteKind.CHECKLIST, listOf("tent", "torch"), emptyList(), null)
        repo.toggleItem(repo.notes.items(id).first { it.text == "tent" })
        val again = repo.autosaveNote(id, "Trip 2", "", app.snapmind.core.NoteKind.CHECKLIST, listOf("tent", "torch", "map"), listOf("outdoors"), null)
        assertEquals(id, again)
        assertEquals(1, repo.notes.all().size)
        assertEquals("Trip 2", repo.notes.get(id)!!.title)
        val items = repo.notes.items(id)
        assertEquals(listOf("tent", "torch", "map"), items.map { it.text })
        assertTrue(items.first { it.text == "tent" }.checked)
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
    }

    @Test fun userTextAndTicksSurviveReprocessing() = runBlocking {
        val id = shot(1)
        val text = "Packing list for the weekend\n- tent\n- torch"
        read(id, text, NoteMode.MANUAL)
        repo.generateNow(id)
        val note = repo.notes.all().single()
        repo.editNote(note.id, note.title, "my own words")
        val item = repo.notes.items(note.id).first()
        repo.notes.updateItem(item.copy(checked = true))
        read(id, "$text\n- stove", NoteMode.MANUAL)
        repo.generateNow(id)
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

    @Test fun textCorrectionSurvivesReadingAgainAndABackup() = runBlocking {
        val id = shot(1)
        read(id, "Quartely repart", NoteMode.MANUAL)
        repo.correctText(id, "Quarterly report")
        read(id, "Quartely repart", NoteMode.MANUAL)
        assertEquals("Quarterly report", repo.textOf(id))
        assertEquals("Quartely repart", repo.shots.ocr(id)!!.text)
        assertEquals(1, repo.search(SearchQueryParser.parse("quarterly", 10_000)).screenshots.size)
        val json = Backup(repo).export()
        db.clearAllTables()
        val again = shot(1)
        Backup(repo).restore(json)
        assertEquals("Quarterly report", repo.textOf(again))
        repo.correctText(again, "")
        assertEquals(null, repo.textOf(again))
    }

    @Test fun backupKeepsWhatRemindersAndSavedLinksPointTo() = runBlocking {
        val id = shot(1)
        repo.saveLinkManually("https://example.com/a", screenshotId = id)
        repo.misc.insert(app.snapmind.data.Reminder(title = "look", screenshotId = id, dueAt = 5))
        val json = Backup(repo).export()
        db.clearAllTables()
        val again = shot(1)
        Backup(repo).restore(json)
        assertEquals(again, repo.misc.allReminders().single().screenshotId)
        assertEquals(again, repo.links.savedAll().single().screenshotId)
    }

    @Test fun japaneseTextIsFoundInTheMiddleOfALine() = runBlocking {
        read(shot(1), "今日は機械学習を勉強した", NoteMode.MANUAL)
        assertEquals(1, repo.search(SearchQueryParser.parse("機械学習", 10_000)).screenshots.size)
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
        repo.setStatus(title, WatchStatus.COMPLETED)
        val json = Backup(repo).export()
        db.clearAllTables()
        shot(1)
        repo.createTitle("Interstellar", MediaKind.MOVIE)
        Backup(repo).restore(json)
        assertEquals(4, repo.watch.all().size)
        assertEquals("COMPLETED", repo.watch.all().single { it.title == "Interstellar" }.status)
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

    private val thread = "Comments\nwhich movie is this?\nReply\nIt's Lantern Harbour (2011)\n24 likes"

    @Test fun answeredCommentBecomesATitleWithATwoSentenceNoteAndStaysRemoved() = runBlocking {
        read(shot(1), thread)
        val t = repo.watch.all().single()
        assertEquals("Lantern Harbour (2011)", t.title)
        assertEquals("MOVIE", t.kind)
        assertEquals("PLANNED", t.status)
        assertTrue("asked about" in t.notes)
        assertTrue(repo.notes.all().isEmpty())
        repo.removeTitle(t.id)
        repo.fillTopics()
        assertTrue(repo.watch.all().single().removed)
    }

    @Test fun lookupFilesAnimeAndWordsAndSendsOnlyNames() = runBlocking {
        app.snapmind.lookup.LookupRunner.forget(context)
        read(shot(1), "Top anime to watch\nPaper Lanterns\nReply\n24 likes")
        read(shot(2), "Word of the day\nSerendipity")
        val sent = mutableListOf<String>()
        val transport = app.snapmind.lookup.LookupTransport { url, body ->
            sent += url + (body ?: "")
            when {
                "wikipedia" in url && "Paper" in url -> """{"query":{"pages":{"1":{"index":1,"title":"Paper Lanterns","description":"2019 Japanese anime television series"}}}}"""
                "wikipedia" in url -> """{"batchcomplete":""}"""
                "anilist" in url -> """{"data":{"Page":{"media":[]}}}"""
                "tvmaze" in url -> "[]"
                "erendipity" in url -> """[{"meanings":[{"definitions":[{"definition":"A happy accident."}]}]}]"""
                else -> null
            }
        }
        app.snapmind.lookup.LookupRunner.run(context, repo, transport, { true }, false, 10)
        val t = repo.watch.all().single()
        assertEquals("ANIME", t.kind)
        assertTrue(t.notes.startsWith("Paper Lanterns is an anime."))
        assertEquals("A happy accident.", repo.vocab.byKey("serendipity")!!.meaning)
        assertTrue(sent.none { "likes" in it })
        app.snapmind.lookup.LookupRunner.forget(context)
    }

    @Test fun titlesWaitForConfirmationAndNoGeneralNoteIsMade() = runBlocking {
        app.snapmind.lookup.LookupRunner.forget(context)
        repo.ingest(shot(1), "Top anime to watch\nPaper Lanterns\nGlass Orchard", "[]", 1, NoteMode.AUTOMATIC, autoNotes = false, verifyOnline = true)
        repo.ingest(shot(2), "The library closes early on Fridays so return the books before five in the evening", "[]", 2, NoteMode.AUTOMATIC, autoNotes = false, verifyOnline = true)
        assertTrue(repo.watch.all().isEmpty())
        assertTrue(repo.notes.attachments().isEmpty())
        val transport = app.snapmind.lookup.LookupTransport { url, _ ->
            when {
                "tvmaze" in url && "Paper" in url -> """[{"show":{"name":"Paper Lanterns","type":"Animation","language":"Japanese","premiered":"2019-04-01"}}]"""
                "tvmaze" in url -> "[]"
                "anilist" in url -> """{"data":{"Page":{"media":[]}}}"""
                else -> null
            }
        }
        app.snapmind.lookup.LookupRunner.run(context, repo, transport, { true }, false, 10)
        assertEquals("ANIME", repo.watch.all().single().kind)
        assertEquals("Glass Orchard", repo.discoveries().first().single().label)
        app.snapmind.lookup.LookupRunner.forget(context)
    }

    @Test fun olderScreenshotsAreSortedOnce() = runBlocking {
        read(shot(1), thread, NoteMode.MANUAL)
        assertTrue(repo.watch.all().isEmpty())
        assertEquals(1, repo.fillTopics())
        assertEquals(0, repo.fillTopics())
    }

    @Test fun aiSkipsPrivateScreenshotsAndDoubtsNamesThatAreNotThere() = runBlocking {
        val store = app.snapmind.ai.AiStore(context)
        store.removeKey(); store.forgetDone()
        store.save("", "", "test-key")
        assertEquals("test-key", store.apiKey())
        read(shot(1), "That quiet film about the keeper, Paper Lanterns, stayed with me for weeks")
        read(shot(2), "WhatsApp\ntyping...\nType a message\nlast seen today\nok see you at 5 then")
        val sent = mutableListOf<String>()
        val transport = app.snapmind.ai.AiTransport { _, _, text ->
            sent += text
            "TOPIC: MOVIE\nTITLE: Paper Lanterns\nNOTE: A quiet film about a keeper. The post says it stayed with them."
        }
        // Off means nothing is sent.
        app.snapmind.ai.AiRunner.run(repo, store, transport, false, 10)
        assertTrue(sent.isEmpty())
        store.setEnabled(true)
        app.snapmind.ai.AiRunner.run(repo, store, transport, false, 10)
        app.snapmind.ai.AiRunner.run(repo, store, transport, false, 10)
        assertEquals(1, sent.size)
        assertEquals("Paper Lanterns", repo.watch.all().single().title)
        assertTrue(repo.watch.all().single().notes.startsWith("A quiet film"))
        val invented = shot(3)
        read(invented, "Someone described a long film with a lighthouse in it", NoteMode.MANUAL)
        app.snapmind.ai.AiRunner.run(repo, store, { _, _, _ -> "TOPIC: MOVIE\nTITLE: Invented Name\nNOTE: A guess." }, false, 10)
        assertEquals(1, repo.watch.all().size)
        assertTrue(repo.discoveries().first().any { it.label == "Invented Name" })
        store.removeKey(); store.forgetDone()
    }
}

@RunWith(AndroidJUnit4::class)
class RepositoryV2Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository

    @Before fun open() { db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build(); repo = Repository(db) }
    @After fun close() = db.close()

    private suspend fun shot(n: Int) = repo.shots.insert(Screenshot(uri = "content://t/$n", displayName = "S_$n.png", sizeBytes = n.toLong(), dateAdded = n * 1000L))

    @Test fun manualNotesNeedNoScreenshotAndSupportPinArchiveTrashUndoDuplicate() = runBlocking {
        val id = repo.createNote("Groceries", "milk", app.snapmind.core.NoteKind.CHECKLIST, items = listOf("milk", "eggs"), labels = listOf("home"))
        assertEquals("USER", repo.notes.get(id)!!.source)
        repo.setPinned(listOf(id), true); assertTrue(repo.notes.get(id)!!.pinned)
        repo.setArchived(listOf(id), true); repo.notes.get(id)!!.let { assertTrue(it.archived); assertTrue(!it.pinned) }
        val copy = repo.duplicateNote(id)!!
        assertEquals(2, repo.notes.items(copy).size); assertEquals(listOf("home"), repo.notes.labels().filter { it.noteId == copy }.map { it.label })
        repo.trash(listOf(id)); assertTrue(repo.notes.observeAll().first().none { it.id == id })
        repo.restoreFromTrash(listOf(id)); assertTrue(repo.notes.observeAll().first().any { it.id == id })
        assertEquals("Groceries (copy)", repo.notes.get(copy)!!.title)
    }

    @Test fun trashPurgeOnlyRemovesOldTrash() = runBlocking {
        val a = repo.createNote("old", "x"); val b = repo.createNote("new", "y")
        repo.trash(listOf(a)); repo.notes.purgeTrash(Long.MAX_VALUE)
        assertEquals(null, repo.notes.get(a)); assertTrue(repo.notes.get(b) != null)
    }

    @Test fun vocabularyIsOnlyRealWordsAndNeverRevivedAfterDelete() = runBlocking {
        val s = shot(1)
        repo.ingest(s, "Vocabulary\n1. ephemeral - lasting a very short time\n2. ubiquitous - found everywhere", "[]", 1, NoteMode.AUTOMATIC)
        assertEquals(2, repo.vocab.all().size)
        val w = repo.vocab.all().first { it.word == "ephemeral" }
        repo.setLearnStatus(w.id, app.snapmind.core.LearnStatus.LEARNED); repo.removeVocab(w.id)
        repo.ingest(s, "Vocabulary\n1. ephemeral - lasting a very short time\n2. ubiquitous - found everywhere", "[]", 1, NoteMode.AUTOMATIC)
        assertTrue(repo.vocab.get(w.id)!!.removed); assertEquals("LEARNED", repo.vocab.get(w.id)!!.status)
        val n = shot(2)
        repo.ingest(n, "Total: 450 rupees\nStatus: delivered\nName: Ravi", "[]", 1, NoteMode.AUTOMATIC)
        assertEquals(2, repo.vocab.all().size)
    }

    @Test fun manualVocabularyRejectsDuplicates() = runBlocking {
        val now = 1L
        assertTrue(repo.saveVocab(app.snapmind.data.Vocab(word = "Candid", matchKey = "", meaning = "honest", createdAt = now, updatedAt = now, source = "USER")))
        assertTrue(!repo.saveVocab(app.snapmind.data.Vocab(word = "candid", matchKey = "", meaning = "again", createdAt = now, updatedAt = now)))
        assertTrue(!repo.saveVocab(app.snapmind.data.Vocab(word = "x", matchKey = "", meaning = " ", createdAt = now, updatedAt = now)))
    }

    @Test fun statusesPlannedToCompletedNeverAutomaticAndMergeKeepsProgress() = runBlocking {
        val a = repo.createTitle("Death Note", MediaKind.ANIME, source = app.snapmind.core.DataSource.USER, year = 2006, genre = "Thriller")
        val b = repo.createTitle("Deathnote 2", MediaKind.ANIME)
        assertEquals("PLANNED", repo.watch.get(a)!!.status)
        repo.setStatus(a, WatchStatus.ON_HOLD); assertEquals("ON_HOLD", repo.watch.get(a)!!.status)
        repo.setStatus(a, WatchStatus.COMPLETED); assertTrue(repo.watch.get(a)!!.completedAt != null)
        repo.mergeTitles(b, a)
        assertTrue(repo.watch.get(b)!!.removed); assertEquals("COMPLETED", repo.watch.get(a)!!.status); assertEquals(2006, repo.watch.get(a)!!.year)
    }

    @Test fun userCorrectionOfCategoryIsRemembered() = runBlocking {
        val s = shot(1)
        repo.ingest(s, "payment successful upi transaction id paid to Ravi", "[]", 1, NoteMode.MANUAL)
        repo.setCategory(s, app.snapmind.core.Category.IDEAS)
        repo.ingest(s, "payment successful upi transaction id paid to Ravi", "[]", 1, NoteMode.MANUAL)
        assertEquals("IDEAS", repo.shots.get(s)!!.category)
    }

    @Test fun manualLinkIsNormalisedDeduplicatedAndNotOpened() = runBlocking {
        val a = repo.saveLinkManually("https://example.com/path", title = "Ex")
        val b = repo.saveLinkManually("https://www.example.com/path/")
        assertTrue(a != null); assertEquals(a, b)
        assertEquals(null, repo.saveLinkManually("not a link"))
    }

    @Test fun backupRoundTripKeepsNewFields() = runBlocking {
        val n = repo.createNote("Pinned", "text", labels = listOf("work")); repo.setPinned(listOf(n), true)
        repo.saveVocab(app.snapmind.data.Vocab(word = "Lucid", matchKey = "", meaning = "clear", createdAt = 1, updatedAt = 1))
        val json = Backup(repo).export()
        db.clearAllTables()
        Backup(repo).restore(json)
        assertTrue(repo.notes.all().single().pinned); assertEquals(listOf("work"), repo.notes.labels().map { it.label })
        assertEquals("Lucid", repo.vocab.all().single().word)
    }
}
