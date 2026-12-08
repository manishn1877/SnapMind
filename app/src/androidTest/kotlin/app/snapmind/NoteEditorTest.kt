package app.snapmind

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.snapmind.ui.NewNoteScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoteEditorTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ui.activity.applicationContext as SnapMindApp

    @Test fun typingSavesTheNoteWithoutPressingSave() {
        ui.setContent { NewNoteScreen(rememberNavController(), "GENERAL") }
        // Nothing is created for an empty editor.
        ui.waitForIdle()
        assertTrue(runBlocking { app.repository.notes.all().none { it.title == "Autosave probe" } })
        ui.onAllNodes(hasSetTextAction())[0].performTextInput("Autosave probe")
        ui.onAllNodes(hasSetTextAction())[1].performTextInput("body text")
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Saved").fetchSemanticsNodes().isNotEmpty() }
        val saved = runBlocking { app.repository.notes.all().filter { it.title == "Autosave probe" } }
        assertEquals(1, saved.size)
        assertEquals("body text", saved.single().userText)
        // Typing more updates the same note instead of creating another.
        ui.onAllNodes(hasSetTextAction())[1].performTextInput(" more")
        ui.waitUntil(8_000) { runBlocking { app.repository.notes.all().firstOrNull { it.title == "Autosave probe" }?.userText == "body text more" } }
        assertEquals(1, runBlocking { app.repository.notes.all().count { it.title == "Autosave probe" } })
        runBlocking { app.repository.notes.all().filter { it.title == "Autosave probe" }.forEach { app.repository.notes.delete(it) } }
    }
}
