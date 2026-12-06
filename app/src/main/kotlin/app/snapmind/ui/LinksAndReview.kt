package app.snapmind.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.Category
import app.snapmind.data.Link
import app.snapmind.data.SavedLink
import app.snapmind.data.Suggestion
import app.snapmind.data.SuggestionType
import kotlinx.coroutines.launch

@Composable
fun LinksScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val links by live(emptyList<Link>()) { repo.links.observeAll() }
    val saved by live(emptyList<SavedLink>()) { repo.links.observeSaved() }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Link?>(null) }
    var openSaved by remember { mutableStateOf<SavedLink?>(null) }
    var adding by remember { mutableStateOf(false) }
    val categories = saved.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    val q = query.trim()
    val savedShown = saved.filter { (category == null || it.category == category) && (q.isEmpty() || listOf(it.url, it.title, it.description, it.domain, it.category).any { f -> f.contains(q, ignoreCase = true) }) }
    val grouped = if (category != null) emptyList() else links.filter { it.value.contains(q, ignoreCase = true) }.groupBy { it.dedupeKey }.values.toList()
    ListPage("Links", back = { nav.popBackStack() }, floating = { FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Save a link") } }) {
        item { OutlinedTextField(query, { query = it }, label = { Text("Search links, titles, domains") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp)) }
        if (categories.isNotEmpty()) item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(category == null, { category = null }, { Text("All") })
                categories.forEach { c -> FilterChip(category == c, { category = if (category == c) null else c }, { Text(c) }) }
            }
        }
        if (savedShown.isEmpty() && grouped.isEmpty()) item { Empty("Links you save and web, e-mail and phone details found in screenshots appear here. Nothing opens until you tap Open.") }
        if (savedShown.isNotEmpty()) item { SectionTitle("Saved") }
        items(savedShown, key = { "v${it.id}" }) { l ->
            ListItem(
                overlineContent = { Text(listOf(l.domain, l.category).filter { it.isNotBlank() }.joinToString(" · ")) },
                headlineContent = { Text(l.title.ifBlank { l.url }, maxLines = 2) },
                supportingContent = { Text(l.description.ifBlank { l.url }, maxLines = 2) },
                modifier = Modifier.clickable { openSaved = l },
            )
        }
        if (grouped.isNotEmpty()) item { SectionTitle("Found in screenshots") }
        items(grouped, key = { "f${it.first().id}" }) { same ->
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
    openSaved?.let { SavedLinkDialog(nav, it) { openSaved = null } }
    if (adding) TextPrompt("Save a link", label = "https://…", onDismiss = { adding = false }) { v ->
        app.scope.launch { if (repo.saveLinkManually(v) == null) toast(app, "That does not look like a web link") }
    }
}

@Composable
private fun SavedLinkDialog(nav: NavHostController, l: SavedLink, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = appContext()
    var step by remember { mutableStateOf("menu") }
    fun save(updated: SavedLink) { app.scope.launch { app.repository.links.updateSaved(updated) } }
    when (step) {
        "title" -> TextPrompt("Title", l.title, onDismiss = onDismiss) { save(l.copy(title = it)) }
        "desc" -> TextPrompt("Description", l.description, multiline = true, onDismiss = onDismiss) { save(l.copy(description = it)) }
        "cat" -> TextPrompt("Category", l.category, "e.g. Reading, Shopping", onDismiss = onDismiss) { save(l.copy(category = it)) }
        "open" -> Confirm("Open this link?", "${l.domain.ifBlank { l.url }}\n${l.url}", "Open", onDismiss) {
            startSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(l.url)).addCategory(Intent.CATEGORY_BROWSABLE))
        }
        "delete" -> Confirm("Remove this saved link?", l.url, "Remove", onDismiss) { app.scope.launch { app.repository.links.deleteSaved(l) } }
        else -> {
            val options = mutableListOf<Pair<String, () -> Unit>>(
                "Open (asks first)" to { step = "open" },
                "Copy link" to { copyText(context, l.url) },
                "Edit title" to { step = "title" },
                "Edit description" to { step = "desc" },
                "Set category" to { step = "cat" },
            )
            l.screenshotId?.let { id -> options += "Show source screenshot" to { nav.openShot(id, listOf(id)) } }
            l.noteId?.let { id -> options += "Show note" to { nav.navigate("note/$id") } }
            options += "Remove" to { step = "delete" }
            Choose(l.title.ifBlank { l.domain.ifBlank { "Link" } }, options, { if (step == "menu") onDismiss() })
        }
    }
}

@Composable
fun ReviewScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val suggestions by live(emptyList<Suggestion>()) { repo.misc.suggestions() }
    val queue = suggestions.filter { it.reason.isNotEmpty() }
    var changing by remember { mutableStateOf<Suggestion?>(null) }
    ListPage("Review queue", back = { nav.popBackStack() }) {
        item { Text("SnapMind was not sure about these. Nothing here is saved until you decide, and your choices are remembered.", Modifier.padding(16.dp)) }
        if (queue.isEmpty()) item { Empty("Nothing to review.") }
        items(queue, key = { "r${it.id}" }) { s ->
            SuggestionCard(s) { nav.openShot(s.screenshotId, listOf(s.screenshotId)) }
            if (s.type == SuggestionType.CATEGORY) TextButtonRow { changing = s }
        }
    }
    changing?.let { s ->
        Choose("Category", Category.entries.map { c -> c.label to { app.scope.launch { repo.setCategory(s.screenshotId, c); repo.misc.deleteSuggestion(s.id) }; Unit } }, { changing = null })
    }
}

@Composable
private fun TextButtonRow(onChange: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onChange, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Choose a different category") }
}
