package app.snapmind.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.LearnStatus
import app.snapmind.data.Screenshot
import app.snapmind.data.Vocab
import kotlinx.coroutines.launch

@Composable
fun VocabularyTab(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val words by live<List<Vocab>?>(null) { repo.vocab.observeAll() }
    var query by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("ALL") }
    val loaded = words
    if (loaded == null) { SkeletonList(); return }
    val q = query.trim().lowercase()
    val shown = loaded.filter { (status == "ALL" || it.status == status) && (q.isEmpty() || it.word.lowercase().contains(q) || it.meaning.lowercase().contains(q)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(query, { query = it }, label = { Text("Search words") }, singleLine = true, modifier = Modifier.weight(1f),
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear search") } })
                TextButton(enabled = loaded.isNotEmpty(), onClick = { nav.navigate("flashcards") }) { Text("Flashcards") }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(status == "ALL", { status = "ALL" }, { Text("All (${loaded.size})") })
                LearnStatus.entries.forEach { s -> FilterChip(status == s.name, { status = s.name }, { Text("${s.label} (${loaded.count { it.status == s.name }})") }) }
            }
        }
        if (shown.isEmpty()) item { Empty(if (loaded.isEmpty()) "No words yet. Screenshots of word lists add words, or tap Add word. Only real word-and-meaning pairs are saved." else "No words match.") }
        items(shown, key = { it.id }) { v ->
            ListItem(
                headlineContent = { Text(v.word) },
                supportingContent = { Text(v.meaning, maxLines = 2) },
                overlineContent = { Text(LearnStatus.from(v.status).label + " · " + (if (v.source == "USER") "You" else "From screenshot")) },
                trailingContent = {
                    TextButton(onClick = {
                        val next = when (LearnStatus.from(v.status)) { LearnStatus.NOT_LEARNED -> LearnStatus.LEARNING; LearnStatus.LEARNING -> LearnStatus.LEARNED; LearnStatus.LEARNED -> LearnStatus.NOT_LEARNED }
                        app.scope.launch { repo.setLearnStatus(v.id, next) }
                    }) { Text("→ " + when (LearnStatus.from(v.status)) { LearnStatus.NOT_LEARNED -> "Learning"; LearnStatus.LEARNING -> "Learned"; LearnStatus.LEARNED -> "Reset" }) }
                },
                modifier = Modifier.clickable { nav.navigate("vocabedit/${v.id}") },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabEditorScreen(nav: NavHostController, id: Long) {
    val app = appContext()
    val repo = app.repository
    val existing by live<Vocab?>(null, id) { kotlinx.coroutines.flow.flow { emit(if (id == 0L) null else repo.vocab.get(id)) } }
    val sources by live(emptyList<Screenshot>(), id) { repo.vocab.sources(id) }
    if (id != 0L && existing == null) { Scaffold { Empty("Loading…", Modifier.padding(it)) }; return }
    VocabForm(nav, existing, sources)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VocabForm(nav: NavHostController, v: Vocab?, sources: List<Screenshot>) {
    val app = appContext()
    var word by rememberSaveable { mutableStateOf(v?.word.orEmpty()) }
    var meaning by rememberSaveable { mutableStateOf(v?.meaning.orEmpty()) }
    var explanation by rememberSaveable { mutableStateOf(v?.explanation.orEmpty()) }
    var example by rememberSaveable { mutableStateOf(v?.example.orEmpty()) }
    var context by rememberSaveable { mutableStateOf(v?.context.orEmpty()) }
    var synonyms by rememberSaveable { mutableStateOf(v?.synonyms.orEmpty()) }
    var antonyms by rememberSaveable { mutableStateOf(v?.antonyms.orEmpty()) }
    var pron by rememberSaveable { mutableStateOf(v?.pronunciation.orEmpty()) }
    var pos by rememberSaveable { mutableStateOf(v?.partOfSpeech.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(v?.notes.orEmpty()) }
    var status by rememberSaveable { mutableStateOf(v?.status ?: LearnStatus.NOT_LEARNED.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (v == null) "Add word" else "Edit word") },
            navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                TextButton(enabled = word.isNotBlank() && meaning.isNotBlank(), onClick = {
                    app.scope.launch {
                        val now = System.currentTimeMillis()
                        val entry = (v ?: Vocab(word = "", matchKey = "", meaning = "", createdAt = now, updatedAt = now, source = "USER")).copy(
                            word = word, meaning = meaning.trim(), explanation = explanation.trim(), example = example.trim(), context = context.trim(), synonyms = synonyms.trim(),
                            antonyms = antonyms.trim(), pronunciation = pron.trim(), partOfSpeech = pos.trim(), notes = notes.trim(), status = status,
                        )
                        if (app.repository.saveVocab(entry)) nav.popBackStack() else toast(app, "That word is already saved")
                    }
                }) { Text("Save") }
            },
        )
    }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (v != null && v.source != "USER") Text("Found by text recognition. Please check it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(word, { word = it }, label = { Text("Word") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(meaning, { meaning = it }, label = { Text("Meaning") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(explanation, { explanation = it }, label = { Text("Simple explanation") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(example, { example = it }, label = { Text("Example sentence") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(context, { context = it }, label = { Text("Where I met it") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(synonyms, { synonyms = it }, label = { Text("Synonyms") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(antonyms, { antonyms = it }, label = { Text("Antonyms") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(pron, { pron = it }, label = { Text("Pronunciation") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(pos, { pos = it }, label = { Text("Part of speech") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LearnStatus.entries.forEach { s -> FilterChip(status == s.name, { status = s.name }, { Text(s.label) }) }
            }
            if (sources.isNotEmpty()) {
                Text("Seen in ${sources.size} screenshot(s)", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sources, key = { it.id }) { s -> Thumbnail(s, Modifier.width(96.dp).height(150.dp).clickable { nav.openShot(s.id, sources.map { it.id }) }) }
                }
            }
            if (v != null) TextButton(onClick = { confirmDelete = true }) { Text("Delete word", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmDelete && v != null) Confirm("Delete “${v.word}”?", "It will not be added again from screenshots.", "Delete", { confirmDelete = false }) {
        app.scope.launch { app.repository.removeVocab(v.id) }; nav.popBackStack()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashcardsScreen(nav: NavHostController) {
    val app = appContext()
    val repo = app.repository
    val words by live(emptyList<Vocab>()) { repo.vocab.observeAll() }
    var onlyUnlearned by rememberSaveable { mutableStateOf(true) }
    var index by rememberSaveable { mutableStateOf(0) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    val seed = rememberSaveable { System.nanoTime() }
    val deck = remember(words.map { it.id to (onlyUnlearned && it.status == LearnStatus.LEARNED.name) }, onlyUnlearned) {
        words.filter { !onlyUnlearned || it.status != LearnStatus.LEARNED.name }.shuffled(java.util.Random(seed))
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Flashcards") }, navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(onlyUnlearned, { onlyUnlearned = true; index = 0; flipped = false }, { Text("Not yet learned") })
                FilterChip(!onlyUnlearned, { onlyUnlearned = false; index = 0; flipped = false }, { Text("All words") })
            }
            if (deck.isEmpty()) { Empty(if (words.isEmpty()) "Add some words first." else "Everything here is marked learned. Switch to All words to review."); return@Column }
            val card = deck[index.coerceIn(0, deck.lastIndex)]
            Text("${index.coerceIn(0, deck.lastIndex) + 1} of ${deck.size}", style = MaterialTheme.typography.labelMedium)
            Card(Modifier.fillMaxWidth().heightIn(min = 220.dp).clickable { flipped = !flipped }) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    if (!flipped) Text(card.word, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(card.meaning, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        if (card.explanation.isNotBlank()) Text(card.explanation, textAlign = TextAlign.Center)
                        if (card.example.isNotBlank()) Text("“${card.example}”", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        if (card.synonyms.isNotBlank()) Text("Similar: ${card.synonyms}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text(if (flipped) "Tap the card to hide the answer" else "Tap the card to show the meaning", style = MaterialTheme.typography.bodySmall)
            fun next(status: LearnStatus?) {
                if (status != null) app.scope.launch { repo.setLearnStatus(card.id, status) }
                flipped = false
                index = if (index + 1 >= deck.size) 0 else index + 1
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { next(LearnStatus.LEARNING) }) { Text("Still learning") }
                Button(onClick = { next(LearnStatus.LEARNED) }) { Text("I know it") }
            }
            TextButton(onClick = { next(null) }) { Text("Skip") }
        }
    }
}
