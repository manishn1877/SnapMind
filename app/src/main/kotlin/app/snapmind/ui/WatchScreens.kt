package app.snapmind.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.MediaKind
import app.snapmind.core.WatchStatus
import app.snapmind.data.MediaTitle
import app.snapmind.data.Reminder
import app.snapmind.data.Screenshot
import app.snapmind.data.Suggestion
import app.snapmind.data.SuggestionType
import app.snapmind.data.Watchlist
import app.snapmind.data.WatchlistEntry
import kotlinx.coroutines.launch

@Composable
fun WatchlistScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val titles by live(emptyList<MediaTitle>()) { repo.watch.observeAll() }
    val lists by live(emptyList<Watchlist>()) { repo.watch.observeLists() }
    val entries by live(emptyList<WatchlistEntry>()) { repo.watch.observeEntries() }
    val suggestions by live(emptyList<Suggestion>()) { repo.misc.suggestions() }
    var listId by rememberSaveable { mutableStateOf(0L) }
    var status by rememberSaveable { mutableStateOf("ALL") }
    var dialog by remember { mutableStateOf("") }
    var newKind by remember { mutableStateOf(MediaKind.ANIME) }
    val inList = if (listId == 0L) null else entries.filter { it.listId == listId }.map { it.titleId }.toSet()
    val shown = titles.filter { (inList == null || it.id in inList) && (status == "ALL" || it.status == status) }
    val proposed = suggestions.filter { it.type == SuggestionType.TITLE }

    ListPage("Watchlist", floating = { FloatingActionButton(onClick = { dialog = "kind" }) { Icon(Icons.Filled.Add, "Add title") } }) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(listId == 0L, { listId = 0 }, { Text("Everything") })
                lists.forEach { l -> FilterChip(listId == l.id, { listId = l.id }, { Text(l.name) }) }
                TextButton(onClick = { dialog = "list" }) { Text("+ List") }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(status == "ALL", { status = "ALL" }, { Text("Any status") })
                WatchStatus.entries.forEach { s -> FilterChip(status == s.name, { status = s.name }, { Text(s.label) }) }
            }
        }
        if (proposed.isNotEmpty()) {
            item { SectionTitle("Waiting for your approval (${proposed.size})") }
            item { TextButton(onClick = { app.scope.launch { proposed.filter { it.possibleTitleId == null }.forEach { repo.accept(it) } } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Add all clear ones") } }
            items(proposed, key = { "s${it.id}" }) { SuggestionCard(it) { nav.openShot(it.screenshotId, listOf(it.screenshotId)) } }
        }
        if (shown.isEmpty()) item { Empty("No titles here. Screenshots of anime, film, show, book or game lists add entries, or tap +.") }
        items(shown, key = { it.id }) { t ->
            ListItem(
                leadingContent = {
                    Checkbox(
                        checked = t.status == WatchStatus.COMPLETED.name,
                        onCheckedChange = { on -> app.scope.launch { repo.setStatus(t.id, if (on) WatchStatus.COMPLETED else WatchStatus.PLANNED) } },
                    )
                },
                headlineContent = { Text(t.title, textDecoration = if (t.status == WatchStatus.COMPLETED.name) TextDecoration.LineThrough else null) },
                supportingContent = { Text(listOfNotNull(MediaKind.from(t.kind).label, WatchStatus.from(t.status).label, t.rating?.let { "★ $it/10" }).joinToString(" · ")) },
                modifier = Modifier.clickable { nav.navigate("title/${t.id}") },
            )
        }
    }
    when (dialog) {
        "kind" -> Choose("What are you adding?", MediaKind.entries.map { k -> k.label to { newKind = k; dialog = "title" } }, { if (dialog == "kind") dialog = "" })
        "title" -> TextPrompt("Add ${newKind.label.lowercase()}", label = "Title", onDismiss = { dialog = "" }) { name -> app.scope.launch { repo.createTitle(name, newKind) } }
        "list" -> TextPrompt("New list", label = "Name", onDismiss = { dialog = "" }) { name -> app.scope.launch { repo.ensureList(name, MediaKind.MOVIE) } }
    }
}

@Composable
fun TitleScreen(nav: NavHostController, id: Long) {
    val app = appContext()
    val repo = app.repository
    val titles by live(emptyList<MediaTitle>()) { repo.watch.observeAll() }
    val lists by live(emptyList<Watchlist>()) { repo.watch.observeLists() }
    val entries by live(emptyList<WatchlistEntry>()) { repo.watch.observeEntries() }
    val sources by live(emptyList<Screenshot>(), id) { repo.watch.sources(id) }
    var dialog by remember { mutableStateOf("") }
    val t = titles.firstOrNull { it.id == id }
    if (t == null) {
        Page("Title", back = { nav.popBackStack() }) { Empty("This entry is not available.", it) }
        return
    }
    val memberOf = entries.filter { it.titleId == id }.map { it.listId }.toSet()
    fun save(updated: MediaTitle) {
        app.scope.launch { if (!repo.saveTitle(updated)) toast(app, "Another entry already has that name") }
    }
    ListPage(t.title, back = { nav.popBackStack() }) {
        item { SectionTitle("Status") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WatchStatus.entries.forEach { s -> FilterChip(t.status == s.name, { app.scope.launch { repo.setStatus(id, s) } }, { Text(s.label) }) }
            }
        }
        item { ListItem(headlineContent = { Text("Title") }, supportingContent = { Text(t.title) }, modifier = Modifier.clickable { dialog = "rename" }) }
        item { ListItem(headlineContent = { Text("Rating") }, supportingContent = { Text(t.rating?.let { "$it / 10" } ?: "Not rated") }, modifier = Modifier.clickable { dialog = "rating" }) }
        item { ListItem(headlineContent = { Text("Completion date") }, supportingContent = { Text(t.completedAt?.let(::formatDate) ?: "Not set") }, modifier = Modifier.clickable { dialog = "date" }) }
        item { ListItem(headlineContent = { Text("Personal notes") }, supportingContent = { Text(t.notes.ifBlank { "Tap to write" }) }, modifier = Modifier.clickable { dialog = "notes" }) }
        item { SectionTitle("Lists") }
        items(lists, key = { it.id }) { l ->
            ListItem(
                headlineContent = { Text(l.name) },
                leadingContent = {
                    Checkbox(l.id in memberOf, { on -> app.scope.launch { if (on) repo.watch.addEntry(WatchlistEntry(l.id, id)) else repo.watch.removeEntry(l.id, id) } })
                },
            )
        }
        item {
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton(onClick = { dialog = "move" }) { Text("Move") }
                TextButton(onClick = { dialog = "remind" }) { Text("Remind me") }
                TextButton(onClick = { dialog = "delete" }) { Text("Delete") }
            }
        }
        if (sources.isNotEmpty()) {
            item { SectionTitle("Seen in ${sources.size} screenshot(s)") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    items(sources, key = { it.id }) { s -> Thumbnail(s, Modifier.width(96.dp).height(150.dp).clickable { nav.openShot(s.id, sources.map { it.id }) }) }
                }
            }
        }
    }
    when (dialog) {
        "rename" -> TextPrompt("Edit title", t.title, onDismiss = { dialog = "" }) { save(t.copy(title = it)) }
        "notes" -> TextPrompt("Personal notes", t.notes, multiline = true, onDismiss = { dialog = "" }) { save(t.copy(notes = it)) }
        "rating" -> Choose("Rating", listOf<Pair<String, () -> Unit>>("No rating" to { save(t.copy(rating = null)) }) + (10 downTo 1).map { r -> "$r / 10" to { save(t.copy(rating = r)) } }, { dialog = "" })
        "date" -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            Choose("Completion date", listOf("Pick date" to { pickDateTime(context) { save(t.copy(completedAt = it)) } }, "Clear" to { save(t.copy(completedAt = null)) }), { dialog = "" })
        }
        "move" -> Choose("Move to", lists.map { l -> l.name to { app.scope.launch { repo.moveTitle(id, l.id) }; Unit } }, { dialog = "" })
        "remind" -> RemindDialog(Reminder(title = t.title, titleId = t.id, dueAt = 0)) { dialog = "" }
        "delete" -> Confirm("Delete entry?", "“${t.title}” is removed from all lists. If it shows up in a new screenshot you will be asked first.", "Delete", { dialog = "" }) {
            app.scope.launch { repo.removeTitle(id) }
            nav.popBackStack()
        }
    }
}
