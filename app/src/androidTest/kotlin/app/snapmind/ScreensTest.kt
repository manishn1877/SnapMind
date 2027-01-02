package app.snapmind

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.snapmind.data.NoteMode
import app.snapmind.data.Screenshot
import app.snapmind.ui.AiScreen
import app.snapmind.ui.NotesScreen
import app.snapmind.ui.SettingsScreen
import app.snapmind.ui.ViewerScreen
import app.snapmind.data.Suggestion
import app.snapmind.editor.Tool
import app.snapmind.ui.DiscoveryInbox
import app.snapmind.ui.ReaderScreen
import app.snapmind.ui.ToolDock
import app.snapmind.ui.ToolGroup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ui.activity.applicationContext as SnapMindApp

    /** Saved so CI can attach real pictures of the screens to the run. */
    private fun capture(name: String) {
        val dir = File(ui.activity.getExternalFilesDir(null), "ui-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun toolDockSwitchesGroupsAndShowsOnlyThatGroupsTools() {
        var group = ToolGroup.MARKUP
        var tool = Tool.PEN
        ui.setContent {
            ToolDock(group, tool, 0, { group = it }, { tool = it }, {}, {}, {}, {}, {}, false)
        }
        ui.onNodeWithText("Highlight").assertExists()
        ui.onAllNodesWithText("Blur").assertCountEquals(0)
        capture("editor-markup")
        ui.onNodeWithText("Privacy").performClick()
        assertEquals(ToolGroup.PRIVACY, group)
        ui.onNodeWithText("Create").performClick()
        assertEquals(ToolGroup.CREATE, group)
    }

    @Test fun readerShowsStructureAndSavesACorrection() {
        val repo = app.repository
        val shotId = runBlocking {
            val id = repo.shots.insert(Screenshot(uri = "content://ui/reader", displayName = "reader.png", sizeBytes = 1, dateAdded = 1000))
            repo.ingest(id, "Reading probe heading\nThe frist paragraph of the probe.", "[]", 1, NoteMode.MANUAL)
            id
        }
        ui.setContent { ReaderScreen(rememberNavController(), shotId) }
        ui.waitUntil(8_000) { ui.onAllNodesWithText("frist", substring = true).fetchSemanticsNodes().isNotEmpty() }
        capture("reader")
        ui.onNodeWithContentDescription("Correct text").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("The first paragraph of the probe.")
        ui.onNodeWithText("Save").performClick()
        ui.waitUntil(8_000) { runBlocking { repo.textOf(shotId) == "The first paragraph of the probe." } }
        ui.onNodeWithText("Showing your corrected text. The image is unchanged.").assertExists()
    }

    @Test fun notesSortTitlesIntoTopicsWithAShortNote() {
        val repo = app.repository
        runBlocking {
            val id = repo.shots.insert(Screenshot(uri = "content://ui/topics", displayName = "topics.png", sizeBytes = 1, dateAdded = 2000))
            repo.ingest(id, "Comments\nwhich movie is this?\nReply\nIt's Lantern Harbour (2011)\n24 likes", "[]", 2, NoteMode.AUTOMATIC)
        }
        ui.setContent { NotesScreen(rememberNavController()) }
        ui.onNodeWithText("Movies").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Lantern Harbour (2011)").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("asked about in the comments", substring = true).assertExists()
        capture("notes-movies")
        ui.onNodeWithText("Others").performScrollTo().performClick()
        capture("library-others")
        ui.onNodeWithText("All notes").performScrollTo().performClick()
        capture("notes-all")
    }

    @Test fun aiReadingIsOffUntilTheUserAgrees() {
        app.ai.removeKey()
        ui.setContent { AiScreen(rememberNavController()) }
        ui.onNodeWithText("Off. Nothing is sent anywhere.").assertExists()
        capture("ai-reading")
        assertTrue(!app.ai.current.enabled)
    }

    @Test fun viewerKeepsItsActionsAtTheBottom() {
        val shotId = runBlocking {
            app.repository.shots.insert(Screenshot(uri = "content://ui/viewer", displayName = "viewer.png", sizeBytes = 1, dateAdded = 3000))
        }
        ui.setContent { ViewerScreen(rememberNavController(), shotId) }
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Delete").fetchSemanticsNodes().isNotEmpty() }
        listOf("Share", "Edit", "Text", "Read", "Info").forEach { ui.onNodeWithText(it).assertExists() }
        capture("viewer")
    }

    @Test fun settingsAreGrouped() {
        ui.setContent { SettingsScreen(rememberNavController()) }
        ui.onNodeWithText("Privacy and data").assertExists()
        capture("settings")
        ui.onNodeWithText("Reading and sorting").performClick()
        ui.onNodeWithText("Sort titles and words online (free)").assertExists()
    }

    @Test fun discoveryCardFilesTheTitleUnderTheChosenCategory() {
        val repo = app.repository
        val shotId = runBlocking { repo.shots.insert(Screenshot(uri = "content://ui/1", displayName = "ui_1.png", sizeBytes = 1, dateAdded = 1000)) }
        runBlocking { repo.misc.suggest(Suggestion(screenshotId = shotId, type = "TITLE", label = "Squid Game UI Probe", kind = "TV", confidence = 0.7, reason = "ASK")) }
        val items = runBlocking { repo.discoveries().first().filter { it.screenshotId == shotId } }
        ui.setContent { DiscoveryInbox(rememberNavController(), items) }
        ui.onNodeWithText("Squid Game UI Probe").assertExists()
        capture("discoveries-inbox")
        // The first match is the drop target at the top, the last is the card's own button.
        ui.onAllNodesWithText("TV").onLast().performClick()
        ui.waitUntil(8_000) { runBlocking { repo.watch.all().any { it.title == "Squid Game UI Probe" } } }
        assertEquals("TV", runBlocking { repo.watch.all().single { it.title == "Squid Game UI Probe" }.kind })
        assertTrue(runBlocking { repo.discoveries().first().none { it.screenshotId == shotId } })
    }
}
