package app.snapmind.ui

import androidx.compose.foundation.clickable
import app.snapmind.core.LinkExtractor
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
import app.snapmind.data.Watchlist
import app.snapmind.data.WatchlistEntry
import kotlinx.coroutines.launch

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
    val context = androidx.compose.ui.platform.LocalContext.current
    fun web(base: String) = startSafely(context, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(base + android.net.Uri.encode(t.title))))
    ListPage(t.title, back = { nav.popBackStack() }) {
        item {
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton(onClick = { web("https://www.google.com/search?q=") }) { Text("Search Google") }
                TextButton(onClick = { web("https://www.imdb.com/find/?q=") }) { Text("Search IMDb") }
            }
        }
        item { SectionTitle("Status") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WatchStatus.entries.forEach { s -> FilterChip(t.status == s.name, { app.scope.launch { repo.setStatus(id, s) } }, { Text(s.label) }) }
            }
        }
        item { ListItem(headlineContent = { Text("Title") }, supportingContent = { Text(t.title) }, modifier = Modifier.clickable { dialog = "rename" }) }
        item { ListItem(headlineContent = { Text("Type") }, supportingContent = { Text(MediaKind.from(t.kind).label) }, trailingContent = { SourceBadge(t.source) }, modifier = Modifier.clickable { dialog = "kind" }) }
        item { ListItem(headlineContent = { Text("Year") }, supportingContent = { Text(t.year?.toString() ?: "Not set") }, modifier = Modifier.clickable { dialog = "year" }) }
        item { ListItem(headlineContent = { Text("Genre") }, supportingContent = { Text(t.genre.ifBlank { "Not set" }) }, modifier = Modifier.clickable { dialog = "genre" }) }
        item { ListItem(headlineContent = { Text("Source link") }, supportingContent = { Text(t.sourceLink.ifBlank { "Not set" }) }, modifier = Modifier.clickable { dialog = if (t.sourceLink.isBlank()) "link" else "linkmenu" }) }
        item { ListItem(headlineContent = { Text("Started") }, supportingContent = { Text(t.startedAt?.let(::formatDate) ?: "Not set") }) }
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
                TextButton(onClick = { dialog = "merge" }) { Text("Merge into…") }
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
        "kind" -> Choose("What is this?", MediaKind.entries.map { k -> k.label to { app.scope.launch { repo.correctTitleKind(id, k) }; Unit } }, { dialog = "" }) {
            Text("Your choice is remembered for future screenshots.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        }
        "year" -> TextPrompt("Year", t.year?.toString().orEmpty(), "e.g. 2019", onDismiss = { dialog = "" }) { v -> v.toIntOrNull()?.takeIf { it in 1870..2100 }?.let { save(t.copy(year = it)) } ?: toast(app, "Enter a year like 2019") }
        "genre" -> TextPrompt("Genre", t.genre, onDismiss = { dialog = "" }) { save(t.copy(genre = it)) }
        "link" -> TextPrompt("Source link", label = "https://…", onDismiss = { dialog = "" }) { v ->
            val ok = LinkExtractor.normalizeWeb(v)
            if (ok == null) toast(app, "That does not look like a web link") else save(t.copy(sourceLink = ok.value))
        }
        "linkmenu" -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            Choose(t.sourceLink, listOf("Open (asks first)" to { dialog = "openlink" }, "Copy" to { copyText(context, t.sourceLink) }, "Change" to { dialog = "link" }, "Remove" to { save(t.copy(sourceLink = "")) }), { if (dialog == "linkmenu") dialog = "" })
        }
        "openlink" -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            Confirm("Open this link?", t.sourceLink, "Open", { dialog = "" }) { startSafely(context, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(t.sourceLink))) }
        }
        "merge" -> Choose("Merge “${t.title}” into", titles.filter { it.id != id }.take(40).map { o -> o.title to { app.scope.launch { repo.mergeTitles(id, o.id) }; nav.popBackStack(); Unit } }, { dialog = "" })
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
