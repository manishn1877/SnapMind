package app.snapmind.ui

import androidx.compose.ui.graphics.luminance
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.snapmind.SnapMindApp
import app.snapmind.app
import app.snapmind.core.DetectedLink
import app.snapmind.core.LinkExtractor
import app.snapmind.core.LinkType
import app.snapmind.core.UrlSafety
import app.snapmind.data.Link
import app.snapmind.data.Reminder
import app.snapmind.data.Screenshot
import app.snapmind.processing.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** The thin light edge that makes a translucent card read as glass. */
@Composable
fun glassBorder() = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = if (MaterialTheme.colorScheme.onSurface.luminance() > 0.5f) 0.16f else 0.7f))

@Composable
fun appContext(): SnapMindApp = LocalContext.current.app

@Composable
fun <T> live(initial: T, key: Any? = Unit, flow: () -> Flow<T>): State<T> =
    remember(key) { flow() }.collectAsStateWithLifecycle(initial)

fun formatDate(millis: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

@Composable
fun Page(
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        bottomBar = bottom,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = { if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = actions,
            )
        },
        floatingActionButton = floating,
    ) { content(Modifier.fillMaxSize().padding(it)) }
}

@Composable
fun ListPage(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, floating: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    Page(title, back, actions, floating) { LazyColumn(it, contentPadding = PaddingValues(bottom = 96.dp), content = content) }
}

@Composable
fun Empty(message: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp))
}

@Composable
fun TextPrompt(title: String, initial: String = "", label: String = "", multiline: Boolean = false, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, label = { Text(label) }, singleLine = !multiline, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = value.isNotBlank(), onClick = { onSave(value.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Confirm(title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Choose(title: String, options: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit, footer: @Composable ColumnScope.() -> Unit = {}) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { (label, action) ->
                    Text(label, Modifier.fillMaxWidth().clickable { onDismiss(); action() }.padding(vertical = 14.dp))
                }
                footer()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

fun pickDateTime(context: Context, onPicked: (Long) -> Unit) {
    val c = Calendar.getInstance()
    DatePickerDialog(context, { _, y, m, d ->
        TimePickerDialog(context, { _, h, min ->
            c.set(y, m, d, h, min, 0)
            onPicked(c.timeInMillis)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

fun nextAt(hour: Int, daysAhead: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_MONTH, daysAhead)
    set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
}.timeInMillis

@Composable
fun RemindDialog(template: Reminder, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    fun set(at: Long) {
        app.scope.launch {
            Reminders.add(app, template.copy(dueAt = at))
            toast(app, "Reminder set for ${formatDate(at)}")
        }
    }
    Choose(
        "Remind me",
        listOf(
            "In 1 hour" to { set(System.currentTimeMillis() + 3_600_000) },
            "This evening (8 pm)" to { set(nextAt(20, 0)) },
            "Tomorrow morning (9 am)" to { set(nextAt(9, 1)) },
            "Pick date and time" to { pickDateTime(context) { set(it) } },
        ),
        onDismiss,
    )
}

fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SnapMind", text))
    toast(context, "Copied")
}

fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: android.content.ActivityNotFoundException) {
        toast(context, "No app can open this")
    }
}

fun shareText(context: Context, text: String) =
    startSafely(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

/** Shares temporary copies, so no other app is ever given access to the originals or private files. */
suspend fun shareShots(context: Context, shots: List<Screenshot>) {
    if (shots.isEmpty()) return
    val uris = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        shots.take(30).mapIndexed { i, s ->
            val ext = s.displayName.substringAfterLast('.', "png").filter(Char::isLetterOrDigit).take(5)
            val file = File(dir, "snapmind_${i + 1}.$ext")
            context.contentResolver.openInputStream(Uri.parse(s.uri))?.use { input -> file.outputStream().use { input.copyTo(it) } }
                ?: throw java.io.IOException("Cannot read ${s.displayName}")
            FileProvider.getUriForFile(context, context.packageName + ".files", file)
        }
    }
    sendUris(context, uris, "image/*", shots.mapNotNull { it.sourceUrl }.distinct().joinToString("\n").ifEmpty { null })
}

fun sendUris(context: Context, uris: List<Uri>, type: String, text: String? = null) {
    val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    intent.type = type
    if (text != null) intent.putExtra(Intent.EXTRA_TEXT, text)
    intent.clipData = ClipData.newRawUri("", uris[0]).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startSafely(context, Intent.createChooser(intent, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

fun Link.detected() = DetectedLink(LinkType.valueOf(type), value, value, domain)

/** Nothing is opened without a tap here, with the destination domain and any warnings in view. */
@Composable
fun LinkDialog(link: Link, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    var editing by remember { mutableStateOf(false) }
    val warnings = UrlSafety.warnings(link.detected())
    if (editing) {
        TextPrompt("Edit link", link.value, onDismiss = onDismiss) { v ->
            app.scope.launch {
                val parsed = LinkExtractor.extract(v).firstOrNull()
                if (parsed == null) toast(app, "That is not a link, e-mail address or phone number")
                else if (app.repository.links.update(link.copy(type = parsed.type.name, value = parsed.value, domain = parsed.domain, dedupeKey = LinkExtractor.dedupeKey(parsed), userEdited = true)) == 0) toast(app, "That link is already listed")
            }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(link.domain ?: link.type.lowercase().replace('_', ' ')) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(link.value)
                warnings.forEach { Text("⚠ $it", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { copyText(context, link.value); onDismiss() }) { Text("Copy") }
                TextButton(onClick = { editing = true }) { Text("Edit") }
                TextButton(onClick = { app.scope.launch { app.repository.links.update(link.copy(dismissed = true)) }; onDismiss() }) { Text("Delete") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val intent = when (LinkType.valueOf(link.type)) {
                    LinkType.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + link.value))
                    LinkType.PHONE -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + link.value))
                    else -> Intent(Intent.ACTION_VIEW, Uri.parse(link.value)).addCategory(Intent.CATEGORY_BROWSABLE)
                }
                startSafely(context, intent)
                onDismiss()
            }) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
