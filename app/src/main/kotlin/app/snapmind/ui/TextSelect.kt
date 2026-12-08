package app.snapmind.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import app.snapmind.data.DiscoveryChoice
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.snapmind.data.OcrResult
import app.snapmind.data.Screenshot
import app.snapmind.data.Vocab
import app.snapmind.processing.Recognition
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lets the user pick recognised lines straight on the screenshot: tap a highlighted line to select it,
 * then copy, share, turn it into a note or save it as a vocabulary word.
 */
@Composable
fun TextSelectLayer(nav: androidx.navigation.NavHostController, shot: Screenshot, onClose: () -> Unit) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
    val ocr by live<OcrResult?>(null, shot.id) { repo.shots.observeOcr(shot.id) }
    val lines = remember(ocr) { ocr?.let { runCatching { Recognition.parseBoxes(it.boxes) }.getOrDefault(emptyList()) } ?: emptyList() }
    var picked by remember(shot.id) { mutableStateOf(emptySet<Int>()) }
    var dialog by remember { mutableStateOf("") }
    var intrinsic by remember(shot.id) { mutableStateOf<Float?>(null) }
    val text = picked.sorted().filter { it in lines.indices }.joinToString("\n") { lines[it].text }
    val primary = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Text(
            when {
                ocr == null -> "Text has not been read yet. Give it a moment and open this again."
                lines.isEmpty() -> "No text was found in this screenshot."
                picked.isEmpty() -> "Tap the highlighted lines you want."
                else -> "${picked.size} line(s) selected"
            },
            color = Color.White, modifier = Modifier.statusBarsPadding().padding(12.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            val ratio = intrinsic ?: if (shot.width > 0 && shot.height > 0) shot.width.toFloat() / shot.height else boxW / boxH
            val dispW = if (boxW / boxH > ratio) boxH * ratio else boxW
            val dispH = dispW / ratio
            val left = (boxW - dispW) / 2
            val top = (boxH - dispH) / 2
            val density = LocalDensity.current
            AsyncImage(
                model = ImageRequest.Builder(context).data(Uri.parse(shot.uri)).size(Size(2160, 4096)).build(),
                contentDescription = shot.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { s -> s.painter.intrinsicSize.let { if (it.width > 0f && it.height > 0f) intrinsic = it.width / it.height } },
            )
            lines.forEachIndexed { i, l ->
                val on = i in picked
                val w = with(density) { ((l.right - l.left) * dispW).toDp() }
                val h = with(density) { ((l.bottom - l.top) * dispH).toDp() }
                Column(
                    Modifier
                        .offset { IntOffset((left + l.left * dispW).roundToInt(), (top + l.top * dispH).roundToInt()) }
                        .width(max(w.value, 16f).dp).height(max(h.value, 18f).dp)
                        .background(if (on) primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(3.dp))
                        .border(1.dp, if (on) primary else Color.White.copy(alpha = 0.35f), RoundedCornerShape(3.dp))
                        .clickable { picked = if (on) picked - i else picked + i },
                ) {}
            }
        }
        // Anchored panel: always inside the visible area, above the system bar and the keyboard.
        Surface(Modifier.fillMaxWidth().navigationBarsPadding().imePadding(), color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picked = lines.indices.toSet() }) { Text("All") }
                    TextButton(onClick = { picked = emptySet() }) { Text("Clear") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Done") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    PanelAction(Icons.Filled.ContentCopy, "Copy", text.isNotEmpty()) { copyText(context, text); toast(app, "Copied") }
                    PanelAction(Icons.Filled.NoteAdd, "Note", text.isNotEmpty()) { dialog = "note" }
                    PanelAction(Icons.Filled.MenuBook, "Word", text.isNotEmpty()) { dialog = "word" }
                    PanelAction(Icons.Filled.Movie, "Discover", text.isNotEmpty()) { dialog = "discover" }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    PanelAction(Icons.Filled.Share, "Share", text.isNotEmpty()) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        startSafely(context, Intent.createChooser(send, "Share text").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    PanelAction(Icons.Filled.Search, "Search", text.isNotEmpty()) { PendingSearch.text = text.replace('\n', ' ').take(80); onClose(); nav.navigate("search") }
                    PanelAction(Icons.Filled.Edit, "Edit", text.isNotEmpty()) { dialog = "edit" }
                    Spacer(Modifier.width(72.dp))
                }
            }
        }
    }
    when (dialog) {
        "note" -> TextPrompt("Note title", initial = text.lines().first().take(60), label = "Title", onDismiss = { dialog = "" }) { title ->
            app.scope.launch { repo.createNote(title.ifBlank { "Note" }, text, screenshotId = shot.id); toast(app, "Note saved") }
        }
        "word" -> TextPrompt("Meaning of \"${text.replace('\n', ' ').take(40)}\"", label = "Meaning", multiline = true, onDismiss = { dialog = "" }) { meaning ->
            val word = text.replace('\n', ' ').trim()
            app.scope.launch {
                val now = System.currentTimeMillis()
                val ok = repo.saveVocab(Vocab(word = word, matchKey = word.lowercase(), meaning = meaning.trim(), context = "", createdAt = now, updatedAt = now))
                toast(app, if (ok) "Word saved" else "Needs a meaning, or the word already exists")
            }
        }
        "discover" -> Choose("Save \"${text.replace('\n', ' ').take(30)}\" as", listOf(DiscoveryChoice.ANIME, DiscoveryChoice.MOVIE, DiscoveryChoice.TV).map { c ->
            c.label to { app.scope.launch { toast(app, repo.addDiscoveryManually(text, shot.id, c)) }; Unit }
        }, { dialog = "" })
        "edit" -> TextPrompt("Edit text, then copy", initial = text, label = "Text", multiline = true, onDismiss = { dialog = "" }) { edited ->
            copyText(context, edited); toast(app, "Copied")
        }
    }
}

@Composable
private fun PanelAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp).graphicsLayer { alpha = if (enabled) 1f else 0.38f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Text handed from the text-selection panel to the Search tab. */
object PendingSearch { var text: String? = null }
