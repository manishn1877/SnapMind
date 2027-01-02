package app.snapmind.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.LinkExtractor
import app.snapmind.core.NoteContent
import app.snapmind.core.NoteKind
import app.snapmind.data.Note
import app.snapmind.data.NoteItem
import app.snapmind.data.NoteLabel
import app.snapmind.data.Screenshot
import kotlinx.coroutines.launch

private val Note.content get() = NoteContent(generated, userText)

private enum class Shelf { NOTES, ARCHIVE, TRASH }

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val prefs by live(app.settings.current) { app.settings.prefs }
    val loaded by live<List<Note>?>(null) { repo.notes.observeAll() }
    val trashed by live(emptyList<Note>()) { repo.notes.observeTrashed() }
    val labels by live(emptyList<NoteLabel>()) { repo.notes.observeLabels() }
    val allItems by live(emptyList<NoteItem>()) { repo.notes.observeAllItems() }
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableStateOf(Shelf.NOTES) }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var topic by rememberSaveable { mutableStateOf(NotesTopic.NOTES) }
    var search by rememberSaveable { mutableStateOf("") }
    val toConfirm = live(emptyList<app.snapmind.data.Suggestion>()) { repo.discoveries() }.value.count { it.type == "TITLE" }
    var sortMenu by remember { mutableStateOf(false) }
    var quickAdd by remember { mutableStateOf(false) }
    var labelDialog by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val labelsByNote = labels.groupBy({ it.noteId }, { it.label })
    val itemsByNote = allItems.groupBy { it.noteId }
    val notes = loaded
    val source = when (shelf) {
        Shelf.NOTES -> notes.orEmpty().filter { !it.archived }
        Shelf.ARCHIVE -> notes.orEmpty().filter { it.archived }
        Shelf.TRASH -> trashed
    }
    val q = query.trim().lowercase()
    val shown = source.filter { n ->
        (label == null || label in labelsByNote[n.id].orEmpty()) &&
            (kind == null || n.kind == kind) &&
            (q.isEmpty() || n.title.lowercase().contains(q) || n.content.visible.lowercase().contains(q) ||
                itemsByNote[n.id].orEmpty().any { it.text.lowercase().contains(q) } || labelsByNote[n.id].orEmpty().any { it.lowercase().contains(q) })
    }.let { list ->
        when (prefs.notesSort) {
            "CREATED" -> list.sortedByDescending { it.createdAt }
            "TITLE" -> list.sortedBy { it.title.lowercase() }
            else -> list.sortedByDescending { it.updatedAt }
        }.let { sorted -> if (shelf == Shelf.NOTES) sorted.sortedByDescending { it.pinned } else sorted }
    }
    val allLabels = labels.map { it.label }.distinct().sorted()
    val selecting = selected.isNotEmpty()

    fun trashWithUndo(ids: List<Long>) {
        scope.launch {
            repo.trash(ids); selected = emptySet()
            val r = snackbar.showSnackbar("${ids.size} moved to trash", "Undo", duration = androidx.compose.material3.SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) repo.restoreFromTrash(ids)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (selecting) TopAppBar(
                title = { Text("${selected.size} selected") },
                navigationIcon = { IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") } },
                actions = {
                    if (shelf == Shelf.TRASH) {
                        TextButton(onClick = { val ids = selected.toList(); scope.launch { repo.restoreFromTrash(ids); selected = emptySet() } }) { Text("Restore") }
                        TextButton(onClick = { val ids = selected.toList(); scope.launch { ids.forEach { repo.deleteForever(it) }; selected = emptySet() } }) { Text("Delete forever") }
                    } else {
                        IconButton(onClick = { val ids = selected.toList(); scope.launch { repo.setPinned(ids, true); selected = emptySet() } }) { Icon(Icons.Filled.PushPin, "Pin") }
                        IconButton(onClick = { val ids = selected.toList(); scope.launch { repo.setArchived(ids, shelf == Shelf.NOTES); selected = emptySet() } }) {
                            Icon(if (shelf == Shelf.NOTES) Icons.Filled.Archive else Icons.Filled.Unarchive, if (shelf == Shelf.NOTES) "Archive" else "Restore")
                        }
                        IconButton(onClick = { labelDialog = true }) { Text("🏷", style = MaterialTheme.typography.titleMedium) }
                        IconButton(onClick = { trashWithUndo(selected.toList()) }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                },
            ) else TopAppBar(
                title = { Text("Library") },
                actions = {
                    if (topic == NotesTopic.NOTES) IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort notes") }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        listOf("UPDATED" to "Last edited", "CREATED" to "Date created", "TITLE" to "Title").forEach { (k, name) ->
                            DropdownMenuItem(text = { Text(name + if (prefs.notesSort == k) "  ✓" else "") }, onClick = { app.settings.update { it.copy(notesSort = k) }; sortMenu = false })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (search.isNotBlank()) Unit
            else if (topic.kinds.isNotEmpty()) ExtendedFloatingActionButton(onClick = { nav.navigate("titleedit/${topic.kinds.first().name}") }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add title") })
            else if (topic == NotesTopic.WORDS) ExtendedFloatingActionButton(onClick = { nav.navigate("vocabedit/0") }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add word") })
            else if (!selecting && shelf != Shelf.TRASH && topic == NotesTopic.NOTES) ExtendedFloatingActionButton(onClick = { quickAdd = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New") })
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
        if (!selecting) {
            SearchField(search) { search = it }
            LookupCard()
            if (toConfirm > 0) androidx.compose.material3.TextButton(onClick = { nav.navigate("watchlist") }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("$toConfirm to confirm") }
        }
        if (search.isNotBlank() && !selecting) SearchBody(nav, search)
        else {
        if (!selecting) androidx.compose.material3.ScrollableTabRow(topic.ordinal, edgePadding = 8.dp) {
            NotesTopic.entries.forEach { t -> androidx.compose.material3.Tab(topic == t, { topic = t }, text = { Text(t.label) }) }
        }
        if (topic == NotesTopic.WORDS) VocabularyTab(nav)
        else if (topic == NotesTopic.OTHERS) OtherList(nav)
        else if (topic != NotesTopic.NOTES) TopicList(nav, topic)
        else LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
            verticalItemSpacing = if (prefs.compact) 6.dp else 10.dp,
            horizontalArrangement = Arrangement.spacedBy(if (prefs.compact) 6.dp else 10.dp),
        ) {
            item(span = StaggeredGridItemSpan.FullLine) {
                Column {
                    OutlinedTextField(
                        query, { query = it }, label = { Text("Search notes") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear search") } },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shelf.entries.forEach { s -> FilterChip(shelf == s, { shelf = s; selected = emptySet() }, { Text(s.name.lowercase().replaceFirstChar { it.uppercase() } + if (s == Shelf.TRASH && trashed.isNotEmpty()) " (${trashed.size})" else "") }) }
                        allLabels.forEach { l -> FilterChip(label == l, { label = if (label == l) null else l }, { Text("#$l") }) }
                    }
                    if (source.map { it.kind }.distinct().size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoteKind.entries.filter { k -> source.any { it.kind == k.name } }.forEach { k -> FilterChip(kind == k.name, { kind = if (kind == k.name) null else k.name }, { Text(k.label) }) }
                    }
                    if (shelf == Shelf.TRASH && trashed.isNotEmpty()) {
                        Row { TextButton(onClick = { scope.launch { repo.notes.emptyTrash() } }) { Text("Empty trash") }; Text("Notes in trash are deleted after 30 days.", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (notes == null) {
                items(6) { Skeleton(height = 110.dp) }
            } else {
                if (shown.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
                    Empty(
                        when {
                            q.isNotEmpty() || label != null || kind != null -> "No notes match. Clear the search or filters."
                            shelf == Shelf.ARCHIVE -> "Archived notes appear here."
                            shelf == Shelf.TRASH -> "Trash is empty."
                            else -> "No notes yet. Tap New to write one, or turn a screenshot into a note from its viewer."
                        },
                    )
                }
                items(shown, key = { it.id }) { n ->
                    val place = if (prefs.reduceAnimations) Modifier else Modifier.animateItem()
                    NoteCard(
                        n, itemsByNote[n.id].orEmpty(), labelsByNote[n.id].orEmpty(), n.id in selected,
                        onClick = { if (selecting) selected = if (n.id in selected) selected - n.id else selected + n.id else nav.navigate("note/${n.id}") },
                        onLongClick = { selected = selected + n.id },
                        modifier = place,
                    )
                }
            }
        }
        }
        }
    }
    if (quickAdd) QuickAddSheet(nav) { quickAdd = false }
    if (labelDialog) TextPrompt("Add labels to ${selected.size} notes", label = "Comma-separated", onDismiss = { labelDialog = false }) { text ->
        val ids = selected.toList()
        scope.launch {
            ids.forEach { id -> repo.setLabels(id, (labelsByNote[id].orEmpty() + text.split(',')).distinct()) }
            selected = emptySet()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(n: Note, items: List<NoteItem>, labels: List<String>, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = NoteColors.tint(n.color)
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else tint?.compositeOver(MaterialTheme.colorScheme.surface) ?: MaterialTheme.colorScheme.surfaceVariant
    Card(
        modifier = modifier.fillMaxWidth().animateContentSize().combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (n.pinned) 3.dp else 0.dp),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (items.isNotEmpty()) {
                items.take(5).forEach { Text((if (it.checked) "☑ " else "☐ ") + it.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (items.size > 5) Text("+${items.size - 5} more", style = MaterialTheme.typography.labelSmall)
            }
            val body = n.content.visible
            if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodySmall, maxLines = if (items.isEmpty()) 9 else 3, overflow = TextOverflow.Ellipsis)
            if (labels.isNotEmpty()) Text(labels.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
        }
    }
}

/** Everything you can add without a screenshot. */
@Composable
fun QuickAddSheet(nav: NavHostController, extra: List<Pair<String, () -> Unit>> = emptyList(), onDismiss: () -> Unit) {
    val entries = extra + listOf<Pair<String, () -> Unit>>(
        "Quick note" to { nav.navigate("newnote/QUICK") },
        "Checklist" to { nav.navigate("newnote/CHECKLIST") },
        "Vocabulary word" to { nav.navigate("vocabedit/0") },
        "Study note" to { nav.navigate("newnote/STUDY") },
        "Link" to { nav.navigate("newnote/LINK") },
        "Idea" to { nav.navigate("newnote/IDEAS") },
        "Anime, movie or show" to { nav.navigate("titleedit/ANIME") },
        "Custom note" to { nav.navigate("newnote/CUSTOM") },
    )
    Choose("Add", entries.map { (label, go) -> label to { onDismiss(); go() } }, onDismiss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewNoteScreen(nav: NavHostController, kindName: String) {
    val app = appContext()
    val kind = NoteKind.from(kindName)
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var labelsText by rememberSaveable { mutableStateOf("") }
    var items by rememberSaveable { mutableStateOf(listOf("")) }
    var noteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var attach by rememberSaveable { mutableStateOf<Long?>(null) }
    var showChecklist by rememberSaveable { mutableStateOf(kind == NoteKind.CHECKLIST) }
    var showLink by rememberSaveable { mutableStateOf(kind == NoteKind.LINK) }
    var showLabels by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableStateOf("") }
    val shots by live(emptyList<Screenshot>()) { app.repository.shots.visible() }
    val attached = shots.firstOrNull { it.id == attach }
    val hasContent = title.isNotBlank() || body.isNotBlank() || url.isNotBlank() || items.any { it.isNotBlank() }
    val saveKind = if (showChecklist && body.isBlank()) NoteKind.CHECKLIST else if (kind == NoteKind.CHECKLIST) NoteKind.GENERAL else kind

    suspend fun save() {
        if (!hasContent) return
        state = "Saving…"
        noteId = app.repository.autosaveNote(noteId, title, body, saveKind, if (showChecklist) items else emptyList(), labelsText.split(','), attach)
        state = "Saved"
    }
    // Autosave shortly after typing stops. Nothing is created until there is something to keep.
    LaunchedEffect(title, body, items, labelsText, attach, showChecklist) {
        if (!hasContent) return@LaunchedEffect
        state = "Editing…"
        kotlinx.coroutines.delay(700)
        save()
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(state.ifEmpty { "New note" }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            navigationIcon = { IconButton(onClick = { app.scope.launch { save(); nav.popBackStack() } }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back, your note is saved automatically") } },
            actions = {
                androidx.compose.material3.FilledTonalButton(enabled = hasContent, onClick = {
                    app.scope.launch {
                        if (url.isNotBlank()) {
                            val normalized = LinkExtractor.normalizeWeb(url.trim())
                            if (normalized == null) { error = "That does not look like a web link"; return@launch }
                            save()
                            noteId?.let { app.repository.saveLinkManually(url, title, body, "", attach, it) }
                        } else save()
                        nav.popBackStack()
                    }
                }) { Text("Done") }
                Spacer(Modifier.width(8.dp))
            },
        )
    }) { padding ->
        Column(Modifier.padding(padding).imePadding().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.foundation.text.BasicTextField(
                title, { title = it }, singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner -> Box { if (title.isEmpty()) Text("Title", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)); inner() } },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            androidx.compose.foundation.text.BasicTextField(
                body, { body = it },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner -> Box { if (body.isEmpty()) Text("Write something…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)); inner() } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            )
            androidx.compose.animation.AnimatedVisibility(showChecklist) {
                Column {
                    items.forEachIndexed { i, text ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckBoxOutlineBlank, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            androidx.compose.material3.TextField(
                                text, { v -> items = items.toMutableList().also { it[i] = v } }, singleLine = true, placeholder = { Text("Item") },
                                colors = androidx.compose.material3.TextFieldDefaults.colors(focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent, focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent),
                                modifier = Modifier.weight(1f),
                            )
                            if (items.size > 1) IconButton(onClick = { items = items.toMutableList().also { it.removeAt(i) } }) { Icon(Icons.Filled.Close, "Remove item") }
                        }
                    }
                    TextButton(onClick = { items = items + "" }) { Text("+ Item") }
                }
            }
            androidx.compose.animation.AnimatedVisibility(showLink) {
                OutlinedTextField(url, { url = it; error = null }, label = { Text("Link") }, singleLine = true, isError = error != null, supportingText = { error?.let { Text(it) } }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            }
            androidx.compose.animation.AnimatedVisibility(showLabels) {
                OutlinedTextField(labelsText, { labelsText = it }, label = { Text("Labels, comma-separated") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            }
            attached?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Thumbnail(it, Modifier.size(width = 56.dp, height = 78.dp).clip(RoundedCornerShape(12.dp)), 160)
                TextButton(onClick = { attach = null }) { Text("Detach") }
            } }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.AssistChip(onClick = { showChecklist = !showChecklist }, label = { Text(if (showChecklist) "Hide checklist" else "Checklist") })
                androidx.compose.material3.AssistChip(onClick = { showLink = !showLink }, label = { Text(if (showLink) "Hide link" else "Link") })
                androidx.compose.material3.AssistChip(onClick = { showLabels = !showLabels }, label = { Text(if (showLabels) "Hide labels" else "Labels") })
                androidx.compose.material3.AssistChip(onClick = { picking = true }, label = { Text(if (attach == null) "Screenshot" else "Change screenshot") })
            }
        }
    }
    if (picking) androidx.compose.material3.AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text("Choose a screenshot") },
        text = {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(shots.take(60).size) { i ->
                    val s = shots[i]
                    Thumbnail(s, Modifier.height(110.dp).combinedClickable(onClick = { attach = s.id; picking = false }), 200)
                }
            }
        },
        confirmButton = { TextButton(onClick = { attach = null; picking = false }) { Text("None") } },
    )
}
