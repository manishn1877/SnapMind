package app.snapmind.ui

import android.net.Uri
import app.snapmind.core.Category
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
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
import app.snapmind.core.MediaKind
import app.snapmind.data.OcrState
import app.snapmind.data.Screenshot
import app.snapmind.data.Suggestion
import app.snapmind.data.SuggestionType
import app.snapmind.processing.Library
import app.snapmind.processing.MediaAccess
import app.snapmind.processing.Work
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(nav: NavHostController) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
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
    val shots by live(emptyList<Screenshot>()) { repo.shots.visible() }
    val viewed by live(emptyList<Screenshot>()) { repo.shots.recentlyViewed() }
    val imported by live(emptyList<Screenshot>()) { repo.shots.recentlyImported() }
    val suggestions by live(emptyList<Suggestion>()) { repo.misc.suggestions() }
    val pending by live(0) { repo.shots.countByState(OcrState.PENDING) }
    val failed by live(0) { repo.shots.countByState(OcrState.FAILED) }
    var quickAdd by remember { mutableStateOf(false) }
    val reviewCount = suggestions.count { it.reason.isNotEmpty() }

    ListPage(
        "SnapMind",
        actions = { IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Filled.Settings, "Settings") } },
        floating = {
            ExtendedFloatingActionButton(
                onClick = { quickAdd = true },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") },
            )
        },
    ) {
        if (access != MediaAccess.FULL) item {
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (access == MediaAccess.PARTIAL) "SnapMind can only see the photos you selected, so new screenshots will not appear by themselves."
                        else "Allow photo access so SnapMind can find your screenshots. They stay on this device. You can also just import images.",
                    )
                    Button(onClick = { permission.launch(Library.permissionsToRequest()) }) { Text("Allow access") }
                    OutlinedButton(onClick = {
                        startSafely(context, android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    }) { Text("Open app settings") }
                }
            }
        }
        if (pending > 0 || failed > 0) item {
            ListItem(
                headlineContent = { Text(if (pending > 0) "Reading text: $pending waiting" else "$failed screenshot(s) could not be read") },
                trailingContent = {
                    if (pending > 0) Row {
                        androidx.compose.material3.TextButton(onClick = { Work.readText(context) }) { Text("Run") }
                        androidx.compose.material3.TextButton(onClick = { Work.cancelReading(context) }) { Text("Stop") }
                    } else androidx.compose.material3.TextButton(onClick = { app.scope.launch { repo.shots.requeue(OcrState.FAILED); Work.readText(app) } }) { Text("Retry") }
                },
            )
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("collections" to "Collections", "links" to "Links", "reminders" to "Reminders", "review" to (if (reviewCount > 0) "Review ($reviewCount)" else "Review")).forEach { (route, label) ->
                    OutlinedButton(onClick = { nav.navigate(route) }, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) { Text(label, maxLines = 1) }
                }
            }
        }
        val plain = suggestions.filter { it.reason.isEmpty() }
        if (plain.isNotEmpty()) {
            item { SectionTitle("Waiting for your approval (${plain.size})") }
            items(plain.take(30), key = { "s${it.id}" }) { SuggestionCard(it) { nav.openShot(it.screenshotId, listOf(it.screenshotId)) } }
        }
        fun strip(title: String, list: List<Screenshot>) {
            if (list.isEmpty()) return
            item { SectionTitle(title) }
            item {
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.id }) { s -> Thumbnail(s, Modifier.width(96.dp).height(150.dp).clickable { nav.openShot(s.id, list.map { it.id }) }) }
                }
            }
        }
        strip("Latest screenshots", shots.take(12))
        strip("Recently viewed", viewed)
        strip("Recently imported", imported)
        if (shots.isEmpty()) item { Empty("Take a screenshot or tap Add to begin.") }
    }
    if (quickAdd) QuickAddSheet(nav, extra = listOf("Import screenshots" to { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })) { quickAdd = false }
}

@Composable
fun SuggestionCard(s: Suggestion, onSource: () -> Unit) {
    val app = appContext()
    val repo = app.repository
    val titles by live(emptyList()) { repo.watch.observeAll() }
    val possible = titles.firstOrNull { it.id == s.possibleTitleId }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable(onClick = onSource)) {
        Column(Modifier.padding(12.dp)) {
            Text(s.label, maxLines = 2)
            Text(
                when (s.type) {
                    SuggestionType.TITLE -> "Add to ${MediaKind.from(s.kind).listName}" + (possible?.let { ". Is this the same as “${it.title}”?" } ?: "")
                    SuggestionType.VOCAB -> "Add word: ${s.body}"
                    SuggestionType.CATEGORY -> "Classify as ${Category.from(s.kind).label}" + if (s.body.isNotBlank()) " (or ${s.body}?)" else ""
                    else -> "New ${s.kind.lowercase()} note"
                },
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )
            if (s.reason.isNotEmpty()) Text(
                when (s.reason) { "AMBIGUOUS" -> "Two categories fit about equally" ; "POSSIBLE_DUPLICATE" -> "Might be one you already have"; else -> "Not sure" } + " · confidence ${(s.confidence * 100).toInt()}%",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.foundation.layout.FlowRow {
                if (possible != null) androidx.compose.material3.TextButton(onClick = { app.scope.launch { repo.accept(s, mergeInto = possible.id) } }) { Text("Same one") }
                androidx.compose.material3.TextButton(onClick = { app.scope.launch { repo.accept(s) } }) { Text(if (possible != null) "Add as new" else "Add") }
                androidx.compose.material3.TextButton(onClick = { app.scope.launch { repo.dismiss(s) } }) { Text("Dismiss") }
            }
        }
    }
}
