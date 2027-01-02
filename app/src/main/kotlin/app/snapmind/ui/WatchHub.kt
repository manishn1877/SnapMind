package app.snapmind.ui

import androidx.compose.foundation.clickable
import app.snapmind.core.LinkExtractor
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import app.snapmind.core.DataSource
import app.snapmind.core.MediaKind
import app.snapmind.core.WatchStatus
import app.snapmind.data.MediaTitle
import kotlinx.coroutines.launch

private enum class WatchTab(val label: String, val kinds: Set<MediaKind>) {
    INBOX("Inbox", emptySet()),
    ANIME("Anime", setOf(MediaKind.ANIME)),
    MOVIES("Movies", setOf(MediaKind.MOVIE, MediaKind.DOCUMENTARY)),
    TV("TV Shows", setOf(MediaKind.TV, MediaKind.WEB_SERIES)),
    VOCAB("Vocabulary", emptySet()),
    OTHER("Books & games", setOf(MediaKind.BOOK, MediaKind.GAME)),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchlistScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val titles by live<List<MediaTitle>?>(null) { repo.watch.observeAll() }
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    val inbox by live(emptyList<app.snapmind.data.Suggestion>()) { repo.discoveries() }
    val pending = inbox.filter { it.type == "TITLE" }
    val tabs = WatchTab.entries.filter { (it != WatchTab.INBOX || pending.isNotEmpty()) && (it != WatchTab.OTHER || titles.orEmpty().any { t -> MediaKind.from(t.kind) in WatchTab.OTHER.kinds }) }
    val tab = tabs[tabIndex.coerceIn(0, tabs.lastIndex)]
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Watch lists") }, navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (tab == WatchTab.VOCAB) nav.navigate("vocabedit/0") else nav.navigate("titleedit/${tab.kinds.firstOrNull()?.name ?: "ANIME"}") },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(if (tab == WatchTab.VOCAB) "Add word" else "Add title") },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            ScrollableTabRow(tabs.indexOf(tab), edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(tab == t, { tabIndex = i }, text = { Text(if (t == WatchTab.INBOX) "Inbox (${pending.size})" else t.label) }) }
            }
            when (tab) {
                WatchTab.INBOX -> DiscoveryInbox(nav, pending)
                WatchTab.VOCAB -> VocabularyTab(nav)
                else -> TitlesTab(nav, tab, titles)
            }
        }
    }
}

@Composable
private fun TitlesTab(nav: NavHostController, tab: WatchTab, loaded: List<MediaTitle>?) {
    val app = appContext()
    val repo = app.repository
    var query by rememberSaveable(tab.name) { mutableStateOf("") }
    var status by rememberSaveable(tab.name) { mutableStateOf("ALL") }
    var sort by rememberSaveable { mutableStateOf("AUTO") }
    var sortMenu by remember { mutableStateOf(false) }
    val motion = !(live(app.settings.current) { app.settings.prefs }.value.reduceAnimations)
    if (loaded == null) { SkeletonList(); return }
    val q = query.trim().lowercase()
    val shown = loaded.filter { MediaKind.from(it.kind) in tab.kinds && (status == "ALL" || WatchStatus.from(it.status).name == status) && (q.isEmpty() || it.title.lowercase().contains(q) || it.genre.lowercase().contains(q)) }
        .let { list ->
            when (sort) {
                "RATING" -> list.sortedByDescending { it.rating ?: -1 }
                "RECENT" -> list.sortedByDescending { it.createdAt }
                "AUTO" -> list.sortedWith(compareBy<MediaTitle> { statusRank(WatchStatus.from(it.status)) }.thenBy { it.title.lowercase() })
                "YEAR" -> list.sortedByDescending { it.year ?: 0 }
                else -> list.sortedBy { it.title.lowercase() }
            }
        }
    val grouped = sort == "AUTO" && status == "ALL"
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(query, { query = it }, label = { Text("Search ${tab.label.lowercase()}") }, singleLine = true, modifier = Modifier.weight(1f),
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear search") } })
                TextButton(onClick = { sortMenu = true }) { Text("Sort") }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    listOf("AUTO" to "Automatic (by status, A–Z)", "NAME" to "Name", "RATING" to "Rating", "RECENT" to "Recently added", "YEAR" to "Year").forEach { (k, n) ->
                        DropdownMenuItem(text = { Text(n + if (sort == k) "  ✓" else "") }, onClick = { sort = k; sortMenu = false })
                    }
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(status == "ALL", { status = "ALL" }, { Text("All") })
                WatchStatus.entries.forEach { s -> FilterChip(status == s.name, { status = s.name }, { Text(s.label) }) }
            }
        }
        if (shown.isEmpty()) item {
            Empty(if (q.isNotEmpty() || status != "ALL") "Nothing matches. Clear the search or filter." else "No ${tab.label.lowercase()} yet. Screenshots of lists add entries, or tap Add title.")
        }
        var lastHeader: WatchStatus? = null
        shown.forEach { t ->
            val st = WatchStatus.from(t.status)
            if (grouped && st != lastHeader) {
                lastHeader = st
                val count = shown.count { WatchStatus.from(it.status) == st }
                item(key = "h${st.name}") { SectionTitle("${st.label} · $count") }
            }
            item(key = t.id) { TitleRow(nav, t, if (motion) Modifier.animateItem() else Modifier) }
        }
    }
}

private fun statusRank(s: WatchStatus) = when (s) {
    WatchStatus.WATCHING -> 0
    WatchStatus.PLANNED -> 1
    WatchStatus.ON_HOLD -> 2
    WatchStatus.COMPLETED -> 3
    WatchStatus.DROPPED -> 4
}

@Composable
private fun TitleRow(nav: NavHostController, t: MediaTitle, modifier: Modifier = Modifier) {
    val app = appContext()
    val repo = app.repository
    run {
        run {
            val done = WatchStatus.from(t.status) == WatchStatus.COMPLETED
            ListItem(
                leadingContent = {
                    // Only a tap here completes an entry; detection never does.
                    Checkbox(done, { on -> app.scope.launch { repo.setStatus(t.id, if (on) WatchStatus.COMPLETED else WatchStatus.PLANNED) } })
                },
                headlineContent = { Text(t.title, textDecoration = if (done) TextDecoration.LineThrough else null, maxLines = 2) },
                supportingContent = { Text(listOfNotNull(t.year?.toString(), WatchStatus.from(t.status).label, t.genre.ifBlank { null }, t.rating?.let { "★ $it/10" }).joinToString(" · ")) },
                modifier = modifier.clickable { nav.navigate("title/${t.id}") },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TitleEditorScreen(nav: NavHostController, initialKind: String) {
    val app = appContext()
    var title by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(MediaKind.from(initialKind).name) }
    var year by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf(WatchStatus.PLANNED.name) }
    var error by remember { mutableStateOf<String?>(null) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Add title") }, navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val y = year.trim().takeIf { it.isNotEmpty() }?.let { it.toIntOrNull()?.takeIf { v -> v in 1870..2100 } ?: run { error = "Enter a year like 2019"; return@TextButton } }
                val l = link.trim().takeIf { it.isNotEmpty() }?.let { LinkExtractor.normalizeWeb(it)?.value ?: run { error = "That does not look like a web link"; return@TextButton } } ?: ""
                app.scope.launch {
                    val id = app.repository.createTitle(title, MediaKind.from(kind), null, DataSource.USER, y, genre.trim(), l)
                    val st = WatchStatus.from(status)
                    if (st != WatchStatus.PLANNED) app.repository.setStatus(id, st)
                    nav.popBackStack(); nav.navigate("title/$id")
                }
            }) { Text("Save") }
        })
    }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Type")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MediaKind.entries.forEach { k -> FilterChip(kind == k.name, { kind = k.name }, { Text(k.label) }) }
            }
            OutlinedTextField(year, { year = it }, label = { Text("Year (optional)") }, singleLine = true, isError = error?.contains("year") == true, supportingText = { error?.let { Text(it) } }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(genre, { genre = it }, label = { Text("Genre (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(link, { link = it }, label = { Text("Source link (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Status")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WatchStatus.entries.forEach { s -> FilterChip(status == s.name, { status = s.name }, { Text(s.label) }) }
            }
        }
    }
}

