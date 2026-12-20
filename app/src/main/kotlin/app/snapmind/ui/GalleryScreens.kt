package app.snapmind.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import app.snapmind.core.AutoNotePolicy
import app.snapmind.data.OcrState
import app.snapmind.processing.Library
import app.snapmind.processing.MediaAccess
import app.snapmind.processing.Work
import app.snapmind.update.UpdateMonitor
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import app.snapmind.core.SearchQueryParser
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.Category
import app.snapmind.core.DateLabels
import app.snapmind.core.PerceptualHash
import app.snapmind.data.Screenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SortOrder(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name"), SIZE("Largest first") }

@Composable
fun GalleryScreen(nav: NavHostController) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
    val prefs by live(app.settings.current) { app.settings.prefs }
    val all by live(emptyList<Screenshot>()) { repo.shots.visible() }
    var access by remember { mutableStateOf(Library.access(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        access = Library.access(context)
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = Library.access(context)
        Work.watch(context, androidx.work.ExistingWorkPolicy.REPLACE)
        Work.scanNow(context)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { importImages(context, it) }
    val pending by live(0) { repo.shots.countByState(OcrState.PENDING) }
    val failed by live(0) { repo.shots.countByState(OcrState.FAILED) }
    var quickAdd by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NEWEST.name) }
    var sorting by remember { mutableStateOf(false) }
    var range by rememberSaveable { mutableStateOf("ANY") }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val folders = remember(all) { all.map { it.relativePath.trimEnd('/').substringAfterLast('/') }.filter { it.isNotBlank() }.distinct().sorted() }
    val textMatches by live(emptySet<Long>(), query) { kotlinx.coroutines.flow.flow { emit(if (query.trim().length < 2) emptySet() else repo.search(SearchQueryParser.parse(query.trim(), System.currentTimeMillis(), java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis)).screenshots.map { it.id }.toSet()) } }
    val tuck = prefs.tuckWatchShots
    val watchCount = remember(all) { all.count { AutoNotePolicy.isWatch(Category.from(it.category)) } }
    val shown = remember(all, filter, sort, range, folder, query, textMatches, tuck) {
        val cutoff = when (range) {
            "DAY" -> DateLabels.startOfPeriod(System.currentTimeMillis(), false)
            "WEEK" -> System.currentTimeMillis() - 7 * 86_400_000L
            "MONTH" -> System.currentTimeMillis() - 30 * 86_400_000L
            "YEAR" -> DateLabels.startOfPeriod(System.currentTimeMillis(), true)
            else -> 0L
        }
        val base = all.filter { (cutoff == 0L || it.dateAdded >= cutoff) && (folder == null || it.relativePath.trimEnd('/').substringAfterLast('/') == folder) && (query.trim().length < 2 || it.id in textMatches || it.displayName.contains(query.trim(), true)) }
        val filtered = when (filter) {
            "ALL" -> if (tuck) base.filter { !AutoNotePolicy.isWatch(Category.from(it.category)) } else base
            "WATCH" -> base.filter { AutoNotePolicy.isWatch(Category.from(it.category)) }
            "FAVORITES" -> base.filter { it.favorite }
            else -> base.filter { it.category == filter }
        }
        when (SortOrder.valueOf(sort)) {
            SortOrder.NEWEST -> filtered
            SortOrder.OLDEST -> filtered.asReversed()
            SortOrder.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            SortOrder.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }
    val dated = sort == SortOrder.NEWEST.name
    Page(
        "SnapMind",
        actions = {
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) { Icon(Icons.Filled.Search, "Search text inside screenshots") }
            IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
            IconButton(onClick = { app.settings.update { it.copy(gridColumns = if (it.gridColumns >= 5) 2 else it.gridColumns + 1) } }) { Icon(Icons.Filled.GridView, "Change grid size") }
        },
        floating = { ExtendedFloatingActionButton(onClick = { quickAdd = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") }) },
    ) { modifier ->
        ShotGrid(
            shown, { nav.openShot(it, shown.map { s -> s.id }) }, modifier,
            emptyMessage = if (all.isEmpty()) "Take a screenshot or tap Add to begin." else "Nothing matches these filters",
            grouped = dated,
            header = {
                Column {
                    val update = UpdateMonitor.availableVersion(context, prefs)
                    if (update != null) {
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("SnapMind $update is available", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                                    Text("Read what changed and choose when to install.", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                                }
                                OutlinedButton(onClick = { nav.navigate("updates") }) { Text("Review") }
                            }
                        }
                    }
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Gallery", style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSecondaryContainer)
                            Text("${shown.size} of ${all.size} screenshots",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                    if (filter != "ALL" || range != "ANY" || folder != null || query.isNotBlank()) {
                        TextButton(onClick = {
                            filter = "ALL"; range = "ANY"; folder = null; query = ""; searching = false
                        }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Clear filters") }
                    }
                    if (access != MediaAccess.FULL) Card(Modifier.fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (access == MediaAccess.PARTIAL) "SnapMind can only see the photos you selected, so new screenshots will not appear by themselves."
                                else "Allow photo access so SnapMind can find your screenshots. They stay on this device. You can also just import images.",
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { permission.launch(Library.permissionsToRequest()) }) { Text("Allow access") }
                                OutlinedButton(onClick = { startSafely(context, android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }) { Text("Settings") }
                            }
                        }
                    }
                    if (pending > 0 || failed > 0) ListItem(
                        headlineContent = { Text(if (pending > 0) "Reading text: $pending waiting" else "$failed screenshot(s) could not be read") },
                        trailingContent = {
                            if (pending > 0) Row {
                                TextButton(onClick = { Work.readText(context) }) { Text("Run") }
                                TextButton(onClick = { Work.cancelReading(context) }) { Text("Stop") }
                            } else TextButton(onClick = { app.scope.launch { repo.shots.requeue(OcrState.FAILED); Work.readText(app) } }) { Text("Retry") }
                        },
                    )
                    androidx.compose.animation.AnimatedVisibility(searching) {
                        OutlinedTextField(query, { query = it }, label = { Text("Search text inside screenshots") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val present = Category.entries.filter { c -> !AutoNotePolicy.isWatch(c) && all.any { it.category == c.name } }
                        val head = listOf("ALL" to "All", "FAVORITES" to "Favorites") + (if (tuck && watchCount > 0) listOf("WATCH" to "Watch ($watchCount)") else emptyList())
                        (head + present.map { it.name to it.label }).forEach { (key, label) ->
                            FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ANY" to "Any date", "DAY" to "Today", "WEEK" to "7 days", "MONTH" to "30 days", "YEAR" to "This year").forEach { (k, n) -> FilterChip(range == k, { range = k }, { Text(n) }) }
                        folders.forEach { f -> FilterChip(folder == f, { folder = if (folder == f) null else f }, { Text(f) }) }
                    }
                }
            },
        )
    }
    if (quickAdd) QuickAddSheet(nav, extra = listOf("Import screenshots" to { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })) { quickAdd = false }
    if (sorting) Choose("Sort by", SortOrder.entries.map { s -> s.label to { sort = s.name } }, { sorting = false })
}

@Composable
fun DuplicatesScreen(nav: NavHostController) {
    val app = appContext()
    val all by live(emptyList<Screenshot>()) { app.repository.shots.visible() }
    var groups by remember { mutableStateOf<List<List<Screenshot>>?>(null) }
    LaunchedEffect(all) {
        groups = withContext(Dispatchers.Default) {
            val byId = all.associateBy { it.id }
            PerceptualHash.groups(all.map { it.id to it.dHash }).map { group -> group.mapNotNull(byId::get) }
        }
    }
    val flat = groups?.flatten().orEmpty()
    Page("Similar images", back = { nav.popBackStack() }) { modifier ->
        Column(modifier) {
            Text("${groups?.size ?: 0} group(s) look alike, shown side by side. Check them before deleting: similar layouts can differ in text.", Modifier.padding(16.dp))
            ShotGrid(flat, { nav.openShot(it, flat.map { s -> s.id }) }, Modifier.fillMaxSize(), if (groups == null) "Comparing…" else "No similar images found")
        }
    }
}
