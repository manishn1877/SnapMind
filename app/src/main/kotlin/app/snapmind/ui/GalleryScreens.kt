package app.snapmind.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import app.snapmind.core.PerceptualHash
import app.snapmind.data.Screenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SortOrder(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name"), SIZE("Largest first") }

@Composable
fun GalleryScreen(nav: NavHostController) {
    val app = appContext()
    val all by live(emptyList<Screenshot>()) { app.repository.shots.visible() }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NEWEST.name) }
    var sorting by remember { mutableStateOf(false) }
    val shown = remember(all, filter, sort) {
        val filtered = when (filter) {
            "ALL" -> all
            "FAVORITES" -> all.filter { it.favorite }
            else -> all.filter { it.category == filter }
        }
        when (SortOrder.valueOf(sort)) {
            SortOrder.NEWEST -> filtered
            SortOrder.OLDEST -> filtered.asReversed()
            SortOrder.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            SortOrder.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }
    Page(
        "Gallery",
        actions = {
            IconButton(onClick = { nav.navigate("duplicates") }) { Icon(Icons.Filled.ContentCopy, "Find similar images") }
            IconButton(onClick = { app.settings.update { it.copy(gridColumns = if (it.gridColumns >= 5) 2 else it.gridColumns + 1) } }) { Icon(Icons.Filled.GridView, "Change grid size") }
            IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
        },
    ) { modifier ->
        Column(modifier) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val present = Category.entries.filter { c -> all.any { it.category == c.name } }
                (listOf("ALL" to "All", "FAVORITES" to "Favorites") + present.map { it.name to it.label }).forEach { (key, label) ->
                    FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
                }
            }
            ShotGrid(shown, { nav.openShot(it, shown.map { s -> s.id }) }, Modifier.fillMaxSize())
        }
    }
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
