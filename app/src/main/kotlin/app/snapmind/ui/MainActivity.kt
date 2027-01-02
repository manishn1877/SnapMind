package app.snapmind.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.snapmind.app
import app.snapmind.data.ThemeMode
import app.snapmind.processing.Library
import app.snapmind.processing.Work
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class OpenRequest(val route: String, val serial: Long = System.nanoTime())

class MainActivity : ComponentActivity() {
    private val requests = MutableStateFlow<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            SnapMindTheme {
                val request by requests.collectAsStateWithLifecycle()
                SnapMindNavigation(request) { requests.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        Work.scanNow(this)
    }

    private fun handle(intent: Intent) {
        val shot = intent.getLongExtra(EXTRA_SHOT, -1)
        when (intent.action) {
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> receive(intent)
            ACTION_OPEN -> if (shot >= 0) requests.value = OpenRequest("viewer/$shot")
            ACTION_EDIT -> if (shot >= 0) requests.value = OpenRequest("editor/$shot")
            ACTION_SHARE -> if (shot >= 0) app.scope.launch { shareShots(this@MainActivity, listOfNotNull(app.repository.shots.get(shot))) }
            ACTION_NOTE -> if (shot >= 0) {
                requests.value = OpenRequest("viewer/$shot")
                app.scope.launch { toast(this@MainActivity, noteFor(this@MainActivity, shot)) }
            }
            ACTION_REMINDERS -> requests.value = OpenRequest("reminders")
            else -> if (intent.getStringExtra("route") == "updates") requests.value = OpenRequest("updates")
        }
    }

    @Suppress("DEPRECATION")
    private fun receive(intent: Intent) {
        val uris: List<Uri> = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
        } else {
            listOfNotNull(if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        }
        importImages(this, uris.take(50), intent.getStringExtra(Intent.EXTRA_TEXT))
        requests.value = OpenRequest("gallery")
    }

    companion object {
        const val EXTRA_SHOT = "shot"
        const val ACTION_OPEN = "app.snapmind.OPEN"
        const val ACTION_EDIT = "app.snapmind.EDIT"
        const val ACTION_NOTE = "app.snapmind.NOTE"
        const val ACTION_SHARE = "app.snapmind.SHARE"
        const val ACTION_REMINDERS = "app.snapmind.REMINDERS"
    }
}

fun toast(context: android.content.Context, message: String) = Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()

fun importImages(context: android.content.Context, uris: List<Uri>, text: String? = null) {
    if (uris.isEmpty()) return
    val app = context.app
    app.scope.launch {
        var done = 0
        var problem: String? = null
        uris.forEach { uri ->
            try {
                Library.import(app, uri, text)
                done++
            } catch (e: java.io.IOException) {
                problem = e.message
            } catch (e: IllegalArgumentException) {
                problem = e.message
            } catch (e: SecurityException) {
                problem = "Access to the image was refused"
            }
        }
        Work.readText(app)
        toast(app, "Imported $done of ${uris.size}" + (problem?.let { ": $it" } ?: ""))
    }
}

/** Reads the text first if that has not happened yet, then makes the note the user asked for. */
suspend fun noteFor(context: android.content.Context, shotId: Long): String {
    val repo = context.app.repository
    val shot = repo.shots.get(shotId) ?: return "Screenshot not found"
    if (repo.shots.ocr(shotId) == null) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            app.snapmind.processing.Ocr(app.snapmind.processing.OcrScript.from(context.app.settings.current.ocrScript)).use { ocr ->
                val r = ocr.read(context.applicationContext, Uri.parse(shot.uri))
                repo.ingest(shotId, r.text, r.boxesJson(), r.hash, app.snapmind.data.NoteMode.MANUAL)
            }
        }
    }
    return repo.generateNow(shotId)
}

@Composable
fun SnapMindTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs by context.app.settings.prefs.collectAsStateWithLifecycle()
    val dark = when (prefs.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val accent = AccentColors.getOrNull(prefs.accent)?.takeIf { prefs.accent > 0 }
    val colors = when {
        accent != null -> if (dark) darkColorScheme(primary = accent.copy(alpha = 1f).let { androidx.compose.ui.graphics.lerp(it, Color.White, 0.55f) }, secondary = Color(0xFFFFD166)) else lightColorScheme(primary = accent, secondary = Color(0xFF7A5A00))
        prefs.dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = Color(0xFFC3B8FF), secondary = Color(0xFFFFD166))
        else -> lightColorScheme(primary = Color(0xFF4B3CB5), secondary = Color(0xFF7A5A00))
    }
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.let { window ->
            androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = glass(colors)) {
        // Screens are see-through; this soft wash of colour is what shows behind the glass.
        val wash = listOf(
            androidx.compose.ui.graphics.lerp(colors.background, colors.primary, if (dark) 0.28f else 0.22f),
            colors.background,
            androidx.compose.ui.graphics.lerp(colors.background, colors.tertiary, if (dark) 0.24f else 0.20f),
        )
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(wash))) {
            CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
        }
    }
}

/** Translucent panels. Dialogs and menus stay nearly solid so their words remain easy to read. */
private fun glass(c: ColorScheme): ColorScheme = c.copy(
    background = Color.Transparent,
    surface = c.surface.copy(alpha = 0.40f),
    surfaceVariant = c.surfaceVariant.copy(alpha = 0.65f),
    surfaceContainerLowest = c.surfaceContainerLowest.copy(alpha = 0.55f),
    surfaceContainerLow = c.surfaceContainerLow.copy(alpha = 0.96f),
    surfaceContainer = c.surfaceContainer.copy(alpha = 0.92f),
    surfaceContainerHighest = c.surfaceContainerHighest.copy(alpha = 0.55f),
)
