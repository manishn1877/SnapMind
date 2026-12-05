package app.snapmind

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.snapmind.editor.EditOp
import app.snapmind.editor.EditProjects
import app.snapmind.editor.Renderer
import app.snapmind.editor.Tool
import app.snapmind.processing.Library
import app.snapmind.processing.MediaAccess
import app.snapmind.processing.Ocr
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
        val bitmap = Bitmap.createBitmap(1080, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f }
        lines.forEachIndexed { i, line -> canvas.drawText(line, 80f, 150f + i * 130f, paint) }
        val file = File(context.cacheDir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    /** The bundled model needs no download and the app holds no internet permission. */
    @Test fun readsTextOnDevice() = runBlocking {
        val result = Ocr().use { it.read(context, image("ocr.png", "Death Note", "Demon Slayer")) }
        assertTrue(result.text, result.text.contains("Death Note"))
        assertTrue(result.text, result.text.contains("Demon Slayer"))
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

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun opensAndNavigates() {
        ui.onNodeWithText("SnapMind").assertExists()
        ui.onNodeWithText("Watchlist").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Everything").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Search").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("Gallery").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Favorites").fetchSemanticsNodes().isNotEmpty() }
    }
}
