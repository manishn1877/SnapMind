package app.snapmind.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.SearchQueryParser
import app.snapmind.core.WatchStatus
import app.snapmind.data.CollectionSummary
import app.snapmind.data.Link
import app.snapmind.data.Reminder
import app.snapmind.data.Screenshot
import app.snapmind.data.SearchResults
import app.snapmind.data.ShotCollection
import app.snapmind.processing.Reminders
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

private val palette = listOf("Violet" to 0xFF4B3CB5, "Blue" to 0xFF1565C0, "Green" to 0xFF2E7D32, "Orange" to 0xFFE65100, "Red" to 0xFFC62828, "Pink" to 0xFFAD1457, "Slate" to 0xFF455A64)
private val icons = listOf("📁", "🎬", "📺", "📚", "🎮", "🛒", "💳", "✈️", "🍔", "💻", "❤️", "⭐")

@Composable
fun CollectionsScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val folders by live(emptyList<CollectionSummary>()) { repo.organize.collectionSummaries() }
    var query by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    ListPage("Collections", back = { nav.popBackStack() }, floating = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New collection") } }) {
        item { OutlinedTextField(query, { query = it }, label = { Text("Search collections") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp)) }
        if (folders.isEmpty()) item { Empty("Create a collection, then long-press screenshots in the gallery to add them.") }
        items(folders.filter { it.name.contains(query, ignoreCase = true) }, key = { it.id }) { f ->
            ListItem(
                leadingContent = { Box(Modifier.size(48.dp).background(Color(f.color), CircleShape), contentAlignment = Alignment.Center) { Text(f.emoji) } },
                headlineContent = { Text(f.name) },
                supportingContent = { Text("${f.count} screenshot(s)") },
                modifier = Modifier.clickable { nav.navigate("collection/${f.id}") },
            )
        }
    }
    if (creating) TextPrompt("New collection", label = "Name", onDismiss = { creating = false }) { name ->
        app.scope.launch {
            if (repo.organize.insertCollection(ShotCollection(name = name, color = palette[0].second, emoji = icons[0], createdAt = System.currentTimeMillis())) <= 0) toast(app, "That name is already used")
        }
    }
}

@Composable
fun CollectionScreen(nav: NavHostController, id: Long) {
    val app = appContext()
    val repo = app.repository
    val folder by live<ShotCollection?>(null, id) { repo.organize.observeCollection(id) }
    val shots by live(emptyList<Screenshot>(), id) { repo.organize.inCollection(id) }
    var dialog by remember { mutableStateOf("") }
    val f = folder
    fun save(updated: ShotCollection) {
        app.scope.launch { if (repo.organize.updateCollection(updated) == 0) toast(app, "That name is already used") }
    }
    Page(f?.let { "${it.emoji} ${it.name}" } ?: "Collection", back = { nav.popBackStack() }, actions = { IconButton(onClick = { dialog = "menu" }) { Icon(Icons.Filled.MoreVert, "Collection actions") } }) {
        ShotGrid(shots, { shot -> nav.openShot(shot, shots.map { s -> s.id }) }, it.fillMaxSize(), "This collection is empty", removeFromCollection = id)
    }
    if (f == null) return
    when (dialog) {
        "menu" -> Choose(f.name, listOf("Rename" to { dialog = "name" }, "Change colour" to { dialog = "color" }, "Change icon" to { dialog = "icon" }, "Delete collection" to { dialog = "delete" }), { if (dialog == "menu") dialog = "" })
        "name" -> TextPrompt("Rename", f.name, onDismiss = { dialog = "" }) { save(f.copy(name = it)) }
        "color" -> Choose("Colour", palette.map { (name, value) -> name to { save(f.copy(color = value)) } }, { dialog = "" })
        "icon" -> Choose("Icon", icons.map { e -> e to { save(f.copy(emoji = e)) } }, { dialog = "" })
        "delete" -> Confirm("Delete collection?", "The screenshots themselves are kept.", "Delete", { dialog = "" }) { app.scope.launch { repo.organize.deleteCollection(f) }; nav.popBackStack() }
    }
}

@Composable
fun LinksScreen(nav: NavHostController) {
    val app = appContext()
    val links by live(emptyList<Link>()) { app.repository.links.observeAll() }
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<Link?>(null) }
    val grouped = links.filter { it.value.contains(query, ignoreCase = true) }.groupBy { it.dedupeKey }.values.toList()
    ListPage("Links", back = { nav.popBackStack() }) {
        item { OutlinedTextField(query, { query = it }, label = { Text("Search links") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp)) }
        if (grouped.isEmpty()) item { Empty("Web addresses, e-mail addresses and phone numbers found in screenshots appear here.") }
        items(grouped, key = { it.first().id }) { same ->
            val l = same.first()
            ListItem(
                overlineContent = { Text(l.domain ?: l.type.lowercase().replace('_', ' ')) },
                headlineContent = { Text(l.value, maxLines = 3) },
                supportingContent = { Text("In ${same.size} screenshot(s)") },
                trailingContent = { IconButton(onClick = { nav.openShot(l.screenshotId, same.map { it.screenshotId }) }) { Icon(Icons.Filled.Edit, "Show screenshot") } },
                modifier = Modifier.clickable { open = l },
            )
        }
    }
    open?.let { LinkDialog(it) { open = null } }
}

@Composable
fun SearchScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    var text by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    var link by remember { mutableStateOf<Link?>(null) }
    val library by live(emptyList<Screenshot>()) { repo.shots.visible() }
    LaunchedEffect(text, library.size) {
        if (text.isBlank()) { results = null; return@LaunchedEffect }
        delay(250)
        val now = System.currentTimeMillis()
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        results = repo.search(SearchQueryParser.parse(text, now, today))
    }
    Page("Search") { modifier ->
        Column(modifier) {
            OutlinedTextField(text, { text = it }, label = { Text("Text, title, link, tag, date…") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            val r = results
            if (r == null) Empty("Try “anime I haven't watched”, “payment screenshots”, “websites last week” or “programming about java”.")
            else {
                val others = r.titles.size + r.notes.size + r.links.size + r.collections.size
                var tab by rememberSaveable { mutableStateOf(true) }
                androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(tab, { tab = true }, { Text("Screenshots (${r.screenshots.size})") })
                    androidx.compose.material3.FilterChip(!tab, { tab = false }, { Text("Everything else ($others)") })
                }
                if (tab) ShotGrid(r.screenshots, { nav.openShot(it, r.screenshots.map { s -> s.id }) }, Modifier.fillMaxSize(), "No matching screenshots")
                else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
                    items(r.titles, key = { "t${it.id}" }) { t -> ListItem(headlineContent = { Text(t.title) }, supportingContent = { Text(WatchStatus.from(t.status).label) }, modifier = Modifier.clickable { nav.navigate("title/${t.id}") }) }
                    items(r.notes, key = { "n${it.id}" }) { n -> ListItem(headlineContent = { Text(n.title) }, supportingContent = { Text("Note") }, modifier = Modifier.clickable { nav.navigate("note/${n.id}") }) }
                    items(r.links, key = { "l${it.id}" }) { l -> ListItem(headlineContent = { Text(l.value) }, supportingContent = { Text("Link") }, modifier = Modifier.clickable { link = l }) }
                    items(r.collections, key = { "c${it.id}" }) { c -> ListItem(headlineContent = { Text("${c.emoji} ${c.name}") }, supportingContent = { Text("Collection") }, modifier = Modifier.clickable { nav.navigate("collection/${c.id}") }) }
                }
            }
        }
    }
    link?.let { LinkDialog(it) { link = null } }
}

@Composable
fun RemindersScreen(nav: NavHostController) {
    val context = LocalContext.current
    val app = appContext()
    val reminders by live(emptyList<Reminder>()) { app.repository.misc.reminders() }
    var creating by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Reminder?>(null) }
    var template by remember { mutableStateOf<Reminder?>(null) }
    ListPage("Reminders", back = { nav.popBackStack() }, floating = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New reminder") } }) {
        if (reminders.isEmpty()) item { Empty("No reminders. Delivery times are approximate because Android batches background work.") }
        items(reminders, key = { it.id }) { r ->
            ListItem(
                leadingContent = { Checkbox(r.done, { done -> app.scope.launch { Reminders.update(app, r.copy(done = done)) } }) },
                headlineContent = { Text(r.title) },
                supportingContent = { Text((if (r.done) "Completed · " else "Pending · ") + formatDate(r.dueAt)) },
                trailingContent = { IconButton(onClick = { app.scope.launch { Reminders.delete(app, r) } }) { Icon(Icons.Filled.Delete, "Cancel reminder") } },
                modifier = Modifier.clickable { naming = r },
            )
        }
    }
    if (creating) TextPrompt("New reminder", label = "What should I remind you about?", onDismiss = { creating = false }) { template = Reminder(title = it, dueAt = 0) }
    template?.let { RemindDialog(it) { template = null } }
    naming?.let { r ->
        Choose(r.title, listOf("Change time" to { pickDateTime(context) { at -> app.scope.launch { Reminders.update(app, r.copy(dueAt = at, done = false)) } } }), { naming = null })
    }
}
