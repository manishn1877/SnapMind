package app.snapmind.ui

import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.data.Backup
import app.snapmind.lookup.LookupWorker
import app.snapmind.data.NoteMode
import app.snapmind.data.OcrState
import app.snapmind.processing.OcrScript
import app.snapmind.data.ThemeMode
import app.snapmind.processing.Reminders
import app.snapmind.processing.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(nav: NavHostController) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
    val prefs by live(app.settings.current) { app.settings.prefs }
    var dialog by remember { mutableStateOf("") }
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) app.scope.launch {
            val json = repo.let { Backup(it).export() }
            withContext(Dispatchers.IO) {
                app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } ?: throw java.io.IOException("Cannot write the file")
            }
            toast(app, "Backup saved. It is not encrypted, so keep it somewhere private.")
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }

    fun restore(uri: Uri) {
        app.scope.launch {
            val message = try {
                val json = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            bytes.write(buffer, 0, n)
                            require(bytes.size() <= Backup.MAX_BYTES) { "Backup file is too large" }
                        }
                        bytes.toString("UTF-8")
                    } ?: throw java.io.IOException("Cannot open the file")
                }
                Backup(repo).restore(json).also { repo.misc.allReminders().filter { !it.done }.forEach { Reminders.schedule(app, it) } }
            } catch (e: org.json.JSONException) {
                "This file is damaged or not a SnapMind backup"
            } catch (e: IllegalArgumentException) {
                e.message ?: "This backup cannot be restored"
            } catch (e: java.io.IOException) {
                e.message ?: "Could not read the file"
            }
            toast(app, message)
        }
    }

    ListPage("Settings", back = { nav.popBackStack() }) {
        item {
            ListItem(
                headlineContent = { Text("Notes", style = androidx.compose.material3.MaterialTheme.typography.titleMedium) },
                supportingContent = { Text("How notes are made") },
                trailingContent = { Icon(if (open == "Notes") Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
                modifier = Modifier.clickable { open = if (open == "Notes") "" else "Notes" },
            )
        }
        if (open == "Notes") {
        NoteMode.entries.filter { it != NoteMode.SUGGESTION }.forEach { mode ->
            item {
                ListItem(
                    leadingContent = { RadioButton(prefs.noteMode == mode, onClick = null) },
                    headlineContent = { Text(mode.label) },
                    supportingContent = { Text(mode.explanation) },
                    modifier = Modifier.clickable { app.settings.update { it.copy(noteMode = mode) } },
                )
            }
        }
        }
        item { androidx.compose.material3.HorizontalDivider() }
        item {
            ListItem(
                headlineContent = { Text("Screenshots", style = androidx.compose.material3.MaterialTheme.typography.titleMedium) },
                supportingContent = { Text("Finding new ones and notifications") },
                trailingContent = { Icon(if (open == "Screenshots") Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
                modifier = Modifier.clickable { open = if (open == "Screenshots") "" else "Screenshots" },
            )
        }
        if (open == "Screenshots") {
        item {
            ListItem(
                headlineContent = { Text("Notify me about new screenshots") },
                supportingContent = { Text("Android may delay this, especially in battery saver or if the app was force-stopped.") },
                trailingContent = { Switch(prefs.notifyOnScreenshot, { on -> app.settings.update { it.copy(notifyOnScreenshot = on) } }) },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Floating bubble (optional)") },
                supportingContent = { Text("Adds a Bubble button to the notification. Needs “display over other apps”. Everything else works without it.") },
                trailingContent = {
                    Switch(prefs.bubbleAction && android.provider.Settings.canDrawOverlays(context), { on ->
                        app.settings.update { it.copy(bubbleAction = on) }
                        if (on && !android.provider.Settings.canDrawOverlays(context)) {
                            startSafely(context, Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
                        }
                    })
                },
            )
        }
        item { ListItem(headlineContent = { Text("Scan for screenshots now") }, modifier = Modifier.clickable { Work.scanNow(context); toast(context, "Scanning") }) }
        }
        item { androidx.compose.material3.HorizontalDivider() }
        item {
            ListItem(
                headlineContent = { Text("Appearance", style = androidx.compose.material3.MaterialTheme.typography.titleMedium) },
                supportingContent = { Text("Theme, colour, layout") },
                trailingContent = { Icon(if (open == "Appearance") Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
                modifier = Modifier.clickable { open = if (open == "Appearance") "" else "Appearance" },
            )
        }
        if (open == "Appearance") {
        item { ListItem(headlineContent = { Text("Theme") }, supportingContent = { Text(prefs.theme.name.lowercase().replaceFirstChar { it.uppercase() }) }, modifier = Modifier.clickable { dialog = "theme" }) }
        item { ListItem(headlineContent = { Text("Dynamic colour (Android 12+)") }, trailingContent = { Switch(prefs.dynamicColor, { on -> app.settings.update { it.copy(dynamicColor = on) } }) }) }
        item { ListItem(headlineContent = { Text("Accent colour") }, supportingContent = { Text(Accents[prefs.accent]) }, modifier = Modifier.clickable { dialog = "accent" }) }
        item { ListItem(headlineContent = { Text("Compact layout") }, supportingContent = { Text("Tighter spacing in lists and note cards.") }, trailingContent = { Switch(prefs.compact, { on -> app.settings.update { it.copy(compact = on) } }) }) }
        item { ListItem(headlineContent = { Text("Reduce animations") }, supportingContent = { Text("Stops loading shimmer and decorative motion.") }, trailingContent = { Switch(prefs.reduceAnimations, { on -> app.settings.update { it.copy(reduceAnimations = on) } }) }) }
        }
        item { androidx.compose.material3.HorizontalDivider() }
        item {
            ListItem(
                headlineContent = { Text("Reading and sorting", style = androidx.compose.material3.MaterialTheme.typography.titleMedium) },
                supportingContent = { Text("Lookup, AI, language, titles and words") },
                trailingContent = { Icon(if (open == "Reading and sorting") Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
                modifier = Modifier.clickable { open = if (open == "Reading and sorting") "" else "Reading and sorting" },
            )
        }
        if (open == "Reading and sorting") {
        item {
            ListItem(
                headlineContent = { Text("Sort titles and words online (free)") },
                supportingContent = { Text("Sends only possible names and single words to Wikipedia, AniList and a dictionary.") },
                trailingContent = { Switch(prefs.lookup == "on", { on -> app.settings.update { it.copy(lookup = if (on) "on" else "off") }; if (on) LookupWorker.enqueue(app) else LookupWorker.cancel(app) }) },
            )
        }
        item { ListItem(headlineContent = { Text("AI reading (optional)") }, supportingContent = { Text(if (app.ai.current.enabled) "On · sends recognised text to ${app.ai.current.host}" else "Off · use your own API key for posts and articles") }, modifier = Modifier.clickable { nav.navigate("ai") }) }
        item { ListItem(headlineContent = { Text("Sort screenshots into topics now") }, supportingContent = { Text("Anime, movies, shows and words, from text already read.") }, modifier = Modifier.clickable { app.scope.launch { val n = repo.fillTopics(prefs.askBeforeAdding, prefs.detectVocabulary); toast(app, if (n == 0) "Nothing new to add" else "$n added") } }) }
        item { ListItem(headlineContent = { Text("How sure before SnapMind decides") }, supportingContent = { Text(when { prefs.confidenceThreshold >= 0.65f -> "Strict · asks more often"; prefs.confidenceThreshold <= 0.4f -> "Relaxed · asks less often"; else -> "Balanced" } + ". Unsure items wait in the review queue.") }, modifier = Modifier.clickable { dialog = "confidence" }) }
        item { ListItem(headlineContent = { Text("Find vocabulary words") }, supportingContent = { Text("Saves only clear word-and-meaning pairs.") }, trailingContent = { Switch(prefs.detectVocabulary, { on -> app.settings.update { it.copy(detectVocabulary = on) } }) }) }
        item { ListItem(headlineContent = { Text("Ask before adding detected titles") }, supportingContent = { Text("Every detected title waits in Discoveries until you choose Anime, Movie, TV or Vocabulary. Off: clear matches are added for you and only unsure ones wait.") }, trailingContent = { Switch(prefs.askBeforeAdding, { on -> app.settings.update { it.copy(askBeforeAdding = on) } }) }) }
        item { ListItem(headlineContent = { Text("Keep watchlist screenshots out of the gallery") }, supportingContent = { Text("Screenshots of anime, movies and shows are filed in the Watch album instead of the main stream.") }, trailingContent = { Switch(prefs.tuckWatchShots, { on -> app.settings.update { it.copy(tuckWatchShots = on) } }) }) }
        item { ListItem(headlineContent = { Text("Fill notes from my screenshots") }, supportingContent = { Text("Makes short notes for screenshots that have a clear subject and no note yet.") }, modifier = Modifier.clickable { app.scope.launch { val n = repo.fillNotes(); toast(app, if (n == 0) "No new notes to make" else "$n note(s) added") } }) }
        item { ListItem(headlineContent = { Text("Tidy up old automatic notes") }, supportingContent = { Text("Moves untouched automatic notes about chats or payments to the trash (restorable for 30 days).") }, modifier = Modifier.clickable { app.scope.launch { val n = repo.tidyAutoNotes(); toast(app, if (n == 0) "Nothing to tidy" else "$n note(s) moved to trash") } }) }
        item { ListItem(headlineContent = { Text("Forget my corrections") }, supportingContent = { Text("Future processing will no longer follow the categories and types you chose.") }, modifier = Modifier.clickable { dialog = "forget" }) }
        }
        item { androidx.compose.material3.HorizontalDivider() }
        item {
            ListItem(
                headlineContent = { Text("Updates", style = androidx.compose.material3.MaterialTheme.typography.titleMedium) },
                supportingContent = { Text("New versions") },
                trailingContent = { Icon(if (open == "Updates") Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
                modifier = Modifier.clickable { open = if (open == "Updates") "" else "Updates" },
            )
        }
        if (open == "Updates") {
        item { ListItem(headlineContent = { Text("App updates") }, supportingContent = { Text("Installed ${app.packageManager.getPackageInfo(app.packageName, 0).versionName}. Check GitHub Releases.") }, modifier = Modifier.clickable { nav.navigate("updates") }) }
        }
        item { androidx.compose.material3.HorizontalDivider() }
        item {
            ListItem(
                headlineContent = { Text("Privacy and data", style = androidx.compose.material3.MaterialTheme.typography.titleMedium) },
                supportingContent = { Text("Backup, restore, permissions") },
                trailingContent = { Icon(if (open == "Privacy and data") Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null) },
                modifier = Modifier.clickable { open = if (open == "Privacy and data") "" else "Privacy and data" },
            )
        }
        if (open == "Privacy and data") {
        item { Text("Screenshots, text and notes stay on this device unless you turn on AI reading, which sends recognised text (never images) to the service you choose. If you turn on online sorting, only possible names and single words go to Wikipedia, AniList and a dictionary. SnapMind has no accounts and no analytics. Opening or sharing something hands it to the app you choose.", Modifier.padding(horizontal = 16.dp)) }
        item { ListItem(headlineContent = { Text("App permissions") }, supportingContent = { Text("Photos, notifications and overlay are managed in Android settings.") }, modifier = Modifier.clickable { startSafely(context, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))) }) }
        item { ListItem(headlineContent = { Text("Export my data") }, supportingContent = { Text("Notes, watchlists, collections, tags, links, reminders. Images are not included.") }, modifier = Modifier.clickable { export.launch("snapmind-backup.json") }) }
        item { ListItem(headlineContent = { Text("Restore from backup") }, supportingContent = { Text("Merges with what is here.") }, modifier = Modifier.clickable { pick.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) }
        item { ListItem(headlineContent = { Text("Delete recognised text") }, supportingContent = { Text("Clears the OCR cache and text search. Notes and watchlists are kept.") }, modifier = Modifier.clickable { dialog = "clear" }) }
        item { ListItem(headlineContent = { Text("Text recognition language") }, supportingContent = { Text(OcrScript.from(prefs.ocrScript).label + ". Used for new screenshots. Kannada, Tamil and Telugu are not supported yet.") }, modifier = Modifier.clickable { dialog = "script" }) }
        item { ListItem(headlineContent = { Text("Read all text again") }, modifier = Modifier.clickable { app.scope.launch { repo.shots.requeue(OcrState.DONE); repo.shots.requeue(OcrState.FAILED); Work.readText(app) } }) }
        item { ListItem(headlineContent = { Text("Show removed screenshots again") }, modifier = Modifier.clickable { app.scope.launch { repo.shots.unhideAll(); Work.scanNow(app) } }) }
        item { ListItem(headlineContent = { Text("About") }, supportingContent = { Text("SnapMind ${app.packageManager.getPackageInfo(app.packageName, 0).versionName} · Apache-2.0 · Text recognition by Google ML Kit, on device") }) }
        }
        item { androidx.compose.material3.HorizontalDivider() }
    }
    when (dialog) {
        "accent" -> Choose("Accent colour", Accents.mapIndexed { i, name -> name to { app.settings.update { it.copy(accent = i, dynamicColor = i == 0) } } }, { dialog = "" })
        "confidence" -> Choose("How sure before SnapMind decides", listOf("Strict" to 0.7f, "Balanced" to 0.5f, "Relaxed" to 0.35f).map { (n, v) -> n to { app.settings.update { it.copy(confidenceThreshold = v) } } }, { dialog = "" })
        "forget" -> Confirm("Forget corrections?", "Categories and types you chose stop being applied to new screenshots. Existing items are unchanged.", "Forget", { dialog = "" }) {
            app.scope.launch { repo.misc.corrections().forEach { repo.misc.deleteCorrection(it.key) }; toast(app, "Corrections forgotten") }
        }
        "script" -> Choose("Text recognition language", OcrScript.entries.map { s -> s.label to { app.settings.update { it.copy(ocrScript = s.name) } } }, { dialog = "" })
        "theme" -> Choose("Theme", ThemeMode.entries.map { m -> m.name.lowercase().replaceFirstChar { it.uppercase() } to { app.settings.update { it.copy(theme = m) } } }, { dialog = "" })
        "clear" -> Confirm("Delete recognised text?", "Searching by screenshot text stops working until the text is read again.", "Delete", { dialog = "" }) {
            Work.cancelReading(app)
            app.scope.launch { repo.clearOcrCache(); toast(app, "Recognised text deleted") }
        }
    }
    restoreFrom?.let { uri -> Confirm("Restore this backup?", "Its contents are merged into your library. Progress you already recorded is kept.", "Restore", { restoreFrom = null }) { restore(uri) } }
}
