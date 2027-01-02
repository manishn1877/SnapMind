package app.snapmind.ui

import app.snapmind.lookup.LookupRunner
import app.snapmind.lookup.LookupWorker
import android.content.Context
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import app.snapmind.app
import app.snapmind.core.BlockType
import app.snapmind.core.OcrLine
import app.snapmind.core.ReadingLayout
import app.snapmind.core.ScreenTextCleaner
import app.snapmind.core.TextBlock
import app.snapmind.data.OcrResult
import app.snapmind.data.OcrState
import app.snapmind.data.Screenshot
import app.snapmind.data.TextCorrection
import app.snapmind.processing.OcrScript
import app.snapmind.processing.Ocr
import app.snapmind.processing.Recognition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lines the recogniser itself rated below this are worth checking. */
private const val DOUBTFUL = 0.5f

@Composable
fun ReaderScreen(nav: NavHostController, id: Long) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
    val shot by live<Screenshot?>(null, id) { repo.shots.observe(id) }
    val ocr by live<OcrResult?>(null, id) { repo.shots.observeOcr(id) }
    val correction by live<TextCorrection?>(null, id) { repo.shots.observeCorrection(id) }
    val lines = remember(ocr) { ocr?.let { runCatching { Recognition.parseBoxes(it.boxes) }.getOrNull() }.orEmpty() }
    val blocks = remember(ocr, correction) {
        correction?.let { ReadingLayout.fromText(it.text) }
            ?: ReadingLayout.blocks(ScreenTextCleaner.clean(lines.map { OcrLine(it.text, it.left, it.top, it.right, it.bottom) }))
                .ifEmpty { ReadingLayout.fromText(ocr?.text.orEmpty()) }
    }
    val fullText = correction?.text ?: ocr?.text.orEmpty()
    val doubtful = if (correction != null) 0 else lines.count { it.confidence > 0f && it.confidence < DOUBTFUL }

    var view by rememberSaveable { mutableStateOf("reading") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var retrying by remember { mutableStateOf(false) }
    var rereading by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<TextBlock?>(null) }

    val prefs = remember { context.getSharedPreferences("reading", Context.MODE_PRIVATE) }
    var size by remember { mutableFloatStateOf(prefs.getFloat("size", 17f)) }
    var spacing by remember { mutableFloatStateOf(prefs.getFloat("spacing", 1.5f)) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = prefs.getInt("at:$id", 0))
    // Remember where reading stopped. The first value is the restored one, or 0 while the text is still loading.
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().drop(1).collect { prefs.edit().putInt("at:$id", it).apply() }
    }

    var speaking by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) { onDispose { engine?.shutdown() } }
    fun speak() {
        if (speaking) { engine?.stop(); speaking = false; return }
        fun start(tts: TextToSpeech) {
            val limit = TextToSpeech.getMaxSpeechInputLength() - 1
            val parts = blocks.flatMap { it.text.chunked(limit) }
            parts.forEachIndexed { i, part ->
                tts.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (i == parts.lastIndex) "last" else "part$i")
            }
            speaking = true
        }
        engine?.let { start(it); return }
        var created: TextToSpeech? = null
        created = TextToSpeech(context.applicationContext) { status ->
            val tts = created
            if (status == TextToSpeech.SUCCESS && tts != null) {
                tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String) {}
                    override fun onDone(utteranceId: String) { if (utteranceId == "last") speaking = false }
                    @Deprecated("Required by the platform class")
                    override fun onError(utteranceId: String) { speaking = false }
                })
                start(tts)
            } else toast(app, "No text-to-speech engine is available on this device")
        }
        engine = created
    }

    Page(
        "Read",
        back = { nav.popBackStack() },
        actions = {
            IconButton(enabled = blocks.isNotEmpty(), onClick = { speak() }) {
                Icon(if (speaking) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp, if (speaking) "Stop reading aloud" else "Read aloud")
            }
            IconButton(enabled = fullText.isNotEmpty(), onClick = { copyText(context, fullText) }) { Icon(Icons.Filled.ContentCopy, "Copy all text") }
            IconButton(onClick = { draft = fullText; editing = true }) { Icon(Icons.Filled.Edit, "Correct text") }
            IconButton(onClick = { retrying = true }) { Icon(Icons.Filled.Refresh, "Read this screenshot again") }
        },
    ) { modifier ->
        Column(modifier) {
            val status = when {
                rereading || shot?.ocrState == OcrState.PENDING -> "Reading this screenshot…"
                shot?.ocrState == OcrState.FAILED && correction == null -> "Text could not be read. ${shot?.ocrError.orEmpty()} Try again, or type the text yourself."
                shot?.ocrState == OcrState.DONE && blocks.isEmpty() -> "No text was found. Try reading it again in another language, or type the text yourself."
                correction != null -> "Showing your corrected text. The image is unchanged."
                doubtful > 0 -> "$doubtful line(s) may be wrong. Check them against the image."
                else -> null
            }
            status?.let {
                Text(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp)).padding(12.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            if (editing) {
                OutlinedTextField(draft, { draft = it }, label = { Text("Text") }, modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                    if (correction != null) TextButton(onClick = { app.scope.launch { repo.correctText(id, "") }; editing = false }) { Text("Use recognised text") }
                    TextButton(onClick = { editing = false }) { Text("Cancel") }
                    TextButton(onClick = { app.scope.launch { repo.correctText(id, draft) }; editing = false }) { Text("Save") }
                }
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(view == "reading", { view = "reading" }, { Text("Reading") })
                    FilterChip(view == "text", { view = "text" }, { Text("Text") })
                    TextButton(onClick = { size = (size - 2f).coerceAtLeast(13f); prefs.edit().putFloat("size", size).apply() }) { Text("A−") }
                    TextButton(onClick = { size = (size + 2f).coerceAtMost(29f); prefs.edit().putFloat("size", size).apply() }) { Text("A+") }
                    TextButton(onClick = { spacing = if (spacing >= 2f) 1.2f else spacing + 0.3f; prefs.edit().putFloat("spacing", spacing).apply() }) { Text("Spacing") }
                }
                val body = MaterialTheme.typography.bodyLarge.copy(fontSize = size.sp, lineHeight = (size * spacing).sp)
                SelectionContainer(Modifier.weight(1f)) {
                    if (view == "text") LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                        itemsIndexed(fullText.lines()) { _, line -> Text(line, style = body) }
                    // Not composed while empty: an empty list would reset the remembered position.
                    } else if (blocks.isNotEmpty()) LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(blocks) { _, block ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                when (block.type) {
                                    BlockType.HEADING -> Text(block.text, Modifier.weight(1f), style = body.copy(fontSize = (size * 1.3f).sp, lineHeight = (size * 1.3f * spacing).sp, fontWeight = FontWeight.Bold))
                                    BlockType.CODE -> Text(block.text, Modifier.weight(1f).horizontalScroll(rememberScrollState()), style = body.copy(fontFamily = FontFamily.Monospace, fontSize = (size * 0.85f).sp), softWrap = false)
                                    else -> Text(block.text, Modifier.weight(1f), style = body)
                                }
                                IconButton(onClick = { chosen = block }) { Icon(Icons.Filled.NoteAdd, "Save this passage to notes", tint = MaterialTheme.colorScheme.outline) }
                            }
                        }
                    }
                }
            }
        }
    }
    chosen?.let { block ->
        Confirm("Save to notes?", block.text.take(200), "Save", { chosen = null }) {
            app.scope.launch { repo.createNote(block.text.lineSequence().first().take(60), block.text, screenshotId = id); toast(app, "Note saved") }
        }
    }
    if (retrying) Choose(
        "Read again as",
        OcrScript.entries.map { script ->
            script.label to {
                // A one-off choice for this screenshot; the default language in Settings is not changed.
                app.scope.launch {
                    rereading = true
                    try { readAgain(context.applicationContext, id, script) }
                    catch (e: java.io.IOException) { toast(app, "Could not open the image: ${e.message.orEmpty()}") }
                    finally { rereading = false }
                }
                Unit
            }
        },
        { retrying = false },
    )
}

private suspend fun readAgain(context: Context, id: Long, script: OcrScript) {
    val app = context.app
    val repo = app.repository
    val shot = repo.shots.get(id) ?: return
    withContext(Dispatchers.Default) {
        Ocr(script).use { ocr ->
            val r = ocr.read(context, Uri.parse(shot.uri))
            val prefs = app.settings.current
            repo.ingest(id, r.text, r.boxesJson(), r.hash, prefs.noteMode, prefs.confidenceThreshold.toDouble(), prefs.detectVocabulary, prefs.askBeforeAdding,
                autoNotes = false, verifyOnline = prefs.lookup == "on")
            LookupRunner.again(app, id)
            LookupWorker.enqueue(app)
        }
    }
}
