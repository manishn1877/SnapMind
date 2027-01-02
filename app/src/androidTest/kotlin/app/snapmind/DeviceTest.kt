package app.snapmind

import android.content.Context
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import app.snapmind.processing.OcrWorker
import app.snapmind.processing.Images
import app.snapmind.data.OcrState
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.test.rule.GrantPermissionRule
import android.provider.MediaStore
import android.content.ContentValues
import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.snapmind.editor.EditOp
import app.snapmind.editor.EditProjects
import app.snapmind.editor.Renderer
import app.snapmind.editor.Tool
import app.snapmind.processing.Library
import app.snapmind.processing.MediaAccess
import app.snapmind.processing.Ocr
import app.snapmind.processing.OcrScript
import app.snapmind.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun image(name: String, vararg lines: String): Uri {
        val file = File(context.cacheDir, name)
        file.outputStream().use { textImage(*lines).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    /** The bundled model needs no download and the app holds no internet permission. */
    @Test fun readsTextOnDevice() = runBlocking {
        val result = Ocr().use { it.read(context, image("ocr.png", "Death Note", "Demon Slayer")) }
        assertTrue(result.text, result.text.contains("Death Note"))
        assertTrue(result.text, result.text.contains("Demon Slayer"))
    }

    @Test fun readsHindiWithTheDevanagariModel() = runBlocking {
        val result = Ocr(OcrScript.DEVANAGARI).use { it.read(context, image("hi.png", "नमस्ते भारत")) }
        assertTrue(result.text, result.text.contains("भारत"))
    }

    @Test(expected = IOException::class)
    fun malformedImageIsAnError(): Unit = runBlocking {
        val file = File(context.cacheDir, "broken.png").apply { writeText("not an image") }
        Ocr().use { it.read(context, Uri.fromFile(file)) }
        Unit
    }

    @Test fun withoutPermissionScanningDoesNothing() = runBlocking {
        if (Library.access(context) == MediaAccess.NONE) assertTrue(Library.sync(context).isEmpty())
    }

    @Test fun editingLeavesTheSourceUntouched() {
        val source = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val ops = listOf(EditOp(Tool.REDACT, listOf(0f, 0f, 0.5f, 1f)), EditOp(Tool.ROTATE), EditOp(Tool.CROP, listOf(0f, 0f, 1f, 0.5f)))
        val out = Renderer.render(source, EditProjects.decode(EditProjects.encode(ops)))
        assertEquals(100, out.width)
        assertEquals(100, out.height)
        assertEquals(Color.BLACK, out.getPixel(50, 50))
        assertEquals(Color.WHITE, source.getPixel(10, 10))
    }
}

/** The real path on a device: a file in the Screenshots folder is found, read and turned into proposals. */
@RunWith(AndroidJUnit4::class)
class PipelineTest {
    @get:Rule val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES)
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun screenshotInMediaStoreIsIndexedReadAndProposed() = runBlocking {
        val repo = context.app.repository
        val name = "Screenshot_pipeline_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Screenshots")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        try {
            val bitmap = textImage("Anime to watch", "Death Note", "Demon Slayer")
            context.contentResolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Library.sync(context)
            Library.sync(context)
            val shot = repo.shots.all().single { it.displayName == name }
            TestListenableWorkerBuilder<OcrWorker>(context).build().doWork()
            // The app's own scheduled worker may be handling the same file, so allow it to finish.
            withTimeout(60_000) { while (repo.shots.get(shot.id)!!.ocrState == OcrState.PENDING) delay(250) }
            assertEquals(OcrState.DONE, repo.shots.get(shot.id)!!.ocrState)
            assertTrue(repo.shots.ocr(shot.id)!!.text.contains("Death Note"))
            val proposed = repo.watch.all().map { it.title }
            assertTrue(proposed.toString(), proposed.containsAll(listOf("Death Note", "Demon Slayer")))
        } finally {
            context.contentResolver.delete(uri, null, null)
        }
    }

    @Test fun savedCopiesAreNotIndexedAsScreenshots() = runBlocking {
        val saved = Images.saveNew(context, textImage("copy"), "Screenshot_edit", jpeg = false)
        try {
            Library.sync(context)
            assertEquals(null, context.app.repository.shots.byUri(saved.toString()))
            assertEquals(1080 to 800, Images.bounds(context, saved))
        } finally {
            context.contentResolver.delete(saved, null, null)
        }
    }
}

private fun textImage(vararg lines: String): Bitmap {
    val bitmap = Bitmap.createBitmap(1080, 800, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f }
    lines.forEachIndexed { i, line -> canvas.drawText(line, 80f, 150f + i * 130f, paint) }
    return bitmap
}

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun shell(cmd: String): String = try {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)).bufferedReader().readText()
    } catch (e: Throwable) { "shell failed: $e" }

    private fun waitForText(text: String) {
        try { ui.waitUntil(8_000) { ui.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() } }
        catch (e: Throwable) {
            val info = "Texts: " + ui.onRoot(useUnmergedTree = true).printToString(40).lines().filter { it.contains("Text =") || it.contains("Selected =") || it.contains("Role =") }.joinToString(",") { it.trim() }.take(2500) +
                " FOCUS: " + shell("dumpsys activity activities").lines().filter { it.contains("ResumedActivity") || it.contains("mFocusedApp") }.joinToString(";") +
                                " LOG: " + shell("logcat -d -t 400 *:E").lines().filter { it.contains("snapmind", true) || it.contains("FATAL") }.takeLast(8).joinToString(";").take(1500)
            throw AssertionError("Never saw \"$text\" >>> " + info.replace("\n", " | "), e)
        }
    }

    /** A picture of the real, themed app for the README. */
    private fun picture(name: String) {
        ui.waitForIdle()
        val dir = java.io.File(ui.activity.getExternalFilesDir(null), "ui-shots").apply { mkdirs() }
        val image = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        java.io.File(dir, "$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun opensAndNavigates() {
        ui.onNodeWithText("SnapMind").assertExists()
        ui.onNodeWithText("Library").performClick()
        waitForText("Add title")
        picture("app-library")
        ui.onNodeWithText("Words").performScrollTo().performClick()
        waitForText("Add word")
        ui.onNodeWithText("More").performClick()
        waitForText("Collections")
        picture("app-more")
        ui.onNodeWithText("My notes").performClick()
        waitForText("New")
        ui.onNodeWithContentDescription("Back").performClick()
        waitForText("Collections")
        ui.onNodeWithText("Watch lists").performClick()
        waitForText("Vocabulary")
        ui.onNodeWithContentDescription("Back").performClick()
        waitForText("Collections")
        ui.onNodeWithText("Gallery").performClick()
        waitForText("Favorites")
    }
}
