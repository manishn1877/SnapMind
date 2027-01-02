package app.snapmind.ui

import android.app.RecoverableSecurityException
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import app.snapmind.core.DateLabels
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.snapmind.app
import app.snapmind.data.CollectionMember
import app.snapmind.data.Screenshot
import app.snapmind.data.ShotCollection
import app.snapmind.editor.Combine
import app.snapmind.processing.Images
import app.snapmind.processing.Work
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A thumbnail decoded at tile size; Coil caches it in memory. */
@Composable
fun Thumbnail(shot: Screenshot, modifier: Modifier = Modifier, size: Int = 360) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(Uri.parse(shot.uri)).size(size).crossfade(true).build(),
        contentDescription = shot.displayName,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun ShotGrid(
    shots: List<Screenshot>,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String = "No screenshots yet",
    removeFromCollection: Long? = null,
    /** Show Today / Yesterday / month headings. Only meaningful when [shots] is sorted by date. */
    grouped: Boolean = false,
    header: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.app
    val prefs by live(app.settings.current) { app.settings.prefs }
    val motion = !prefs.reduceAnimations
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val chosen = shots.filter { it.id in selected }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val sections = remember(shots, grouped) {
        if (!grouped) listOf("" to shots)
        else {
            val now = System.currentTimeMillis()
            shots.groupBy { DateLabels.of(it.dateAdded, now) }.toList()
        }
    }
    val min = when (prefs.gridColumns) { 2 -> 160; 3 -> 110; 4 -> 84; else -> 68 }
    Column(modifier) {
        androidx.compose.animation.AnimatedVisibility(chosen.isNotEmpty()) { SelectionBar(chosen, removeFromCollection) { selected = emptySet() } }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(min.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 8.dp, end = 8.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (header != null) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
            if (shots.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { Empty(emptyMessage) }
            sections.forEach { (label, list) ->
                if (label.isNotEmpty()) item(key = "h$label", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp))
                }
                items(list, key = { it.id }) { shot ->
                    val place = if (motion) Modifier.animateItem() else Modifier
                    ShotTile(
                        shot, shot.id in selected, motion,
                        onClick = {
                            when {
                                selected.isEmpty() -> onOpen(shot.id)
                                shot.id in selected -> { selected = selected - shot.id }
                                else -> { selected = selected + shot.id }
                            }
                        },
                        onLongClick = { selected = selected + shot.id },
                        modifier = place,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShotTile(shot: Screenshot, selected: Boolean, motion: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier) {
    val scale by androidx.compose.animation.core.animateFloatAsState(if (selected) 0.9f else 1f, androidx.compose.animation.core.tween(if (motion) 150 else 0), label = "tile")
    Box(
        modifier.aspectRatio(0.7f).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select"),
    ) {
        Thumbnail(shot, Modifier.fillMaxSize())
        if (!selected) {
            val context = LocalContext.current
            val app = context.app
            IconButton(
                onClick = {
                    app.scope.launch {
                        try {
                            app.repository.shots.setFavorite(listOf(shot.id), !shot.favorite)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(context, "Could not update favorite")
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
            ) {
                Icon(
                    if (shot.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    if (shot.favorite) "Remove from favorites" else "Add to favorites",
                    tint = if (shot.favorite) Color(0xFFFF7590) else Color.White,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50)).padding(6.dp),
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(selected, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))) {
                Icon(Icons.Filled.CheckCircle, "Selected", tint = Color.White, modifier = Modifier.padding(6.dp))
            }
        }
    }
}

@Composable
private fun SelectionBar(chosen: List<Screenshot>, collectionId: Long?, clear: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val repo = app.repository
    var more by remember { mutableStateOf(false) }
    var folders by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val ids = chosen.map { it.id }
    // Oldest first is the natural order for stitching and documents.
    val ordered = chosen.sortedBy { it.dateAdded }.map { Uri.parse(it.uri) }

    val delete = rememberDeleter(clear)

    fun create(label: String, block: suspend () -> String) {
        clear()
        app.scope.launch {
            toast(app, "$label…")
            val message = try {
                block()
            } catch (e: IllegalArgumentException) {
                e.message ?: "$label failed"
            } catch (e: java.io.IOException) {
                e.message ?: "$label failed"
            } catch (e: OutOfMemoryError) {
                "Not enough memory. Try fewer images."
            }
            toast(app, message)
        }
    }

    Surface(tonalElevation = 4.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = clear) { Icon(Icons.Filled.Close, "Clear selection") }
            Text("${chosen.size} selected", Modifier.weight(1f))
            IconButton(onClick = { val value = !chosen.all { it.favorite }; app.scope.launch { repo.shots.setFavorite(ids, value) }; clear() }) { Icon(Icons.Filled.Favorite, "Toggle favorite") }
            IconButton(onClick = { folders = true }) { Icon(Icons.Filled.CreateNewFolder, "Add to collection") }
            IconButton(onClick = { app.scope.launch { shareShots(context, chosen) } }) { Icon(Icons.Filled.Share, "Share") }
            IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "More actions") }
        }
    }
    if (folders) CollectionPicker(ids, onDismiss = { folders = false })
    if (tagging) TextPrompt("Add tag", label = "Tag", onDismiss = { tagging = false }) { tag -> app.scope.launch { ids.forEach { repo.addTag(it, tag) } }; clear() }
    if (deleting) Confirm("Delete original files?", "${chosen.size} image file(s) will be permanently deleted from this device. This cannot be undone.", "Delete", { deleting = false }) { delete(chosen) }
    if (more) {
        val options = mutableListOf<Pair<String, () -> Unit>>(
            "Add tag" to { tagging = true },
            "Stitch into one long image" to {
                create("Stitching") {
                    withContext(Dispatchers.Default) {
                        val (image, joins) = Combine.stitch(app, ordered)
                        Images.saveNew(app, image, "Stitched", jpeg = false)
                        "Saved to Pictures/SnapMind. Overlap removed at $joins of ${ordered.size - 1} joins."
                    }
                }
            },
            "Make a collage" to {
                create("Making collage") {
                    withContext(Dispatchers.Default) { Images.saveNew(app, Combine.collage(app, ordered), "Collage", jpeg = true); "Saved to Pictures/SnapMind" }
                }
            },
            "Export as PDF" to {
                create("Creating PDF") {
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(app.cacheDir, "shared").apply { mkdirs() }
                        File(dir, "SnapMind_${System.currentTimeMillis()}.pdf").also { f -> f.outputStream().use { Combine.pdf(app, ordered, it) } }
                    }
                    sendUris(app, listOf(FileProvider.getUriForFile(app, app.packageName + ".files", file)), "application/pdf")
                    "PDF ready"
                }
            },
        )
        if (collectionId != null) options += "Remove from this collection" to { app.scope.launch { repo.organize.removeMembers(collectionId, ids) }; clear() }
        options += "Delete original files…" to { deleting = true }
        Choose("${chosen.size} selected", options, { more = false })
    }
}

@Composable
fun CollectionPicker(shotIds: List<Long>, onDismiss: () -> Unit) {
    val context: Context = LocalContext.current
    val app = context.app
    val repo = app.repository
    val folders by live(emptyList()) { repo.organize.collectionSummaries() }
    var creating by remember { mutableStateOf(false) }
    fun add(id: Long, name: String) {
        app.scope.launch {
            shotIds.forEach { repo.organize.addMember(CollectionMember(id, it)) }
            toast(app, "Added to $name")
        }
    }
    if (creating) {
        TextPrompt("New collection", label = "Name", onDismiss = onDismiss) { name ->
            app.scope.launch {
                val id = repo.organize.insertCollection(ShotCollection(name = name, color = 0xFF4B3CB5, emoji = "📁", createdAt = System.currentTimeMillis()))
                if (id > 0) add(id, name) else toast(app, "A collection with that name already exists")
            }
        }
    } else {
        AlertDialogList("Add to collection", folders.map { f -> "${f.emoji}  ${f.name}" to { add(f.id, f.name); onDismiss() } }, onDismiss) { creating = true }
    }
}

@Composable
private fun AlertDialogList(title: String, options: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit, onNew: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn {
                items(options.size) { i ->
                    Text(options[i].first, Modifier.fillMaxWidth().combinedClickable(onClick = options[i].second).padding(vertical = 14.dp))
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onNew) { Text("New collection") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Deletes image files from the phone, so they leave the gallery app too. Android shows its own
 * confirmation for pictures SnapMind did not create.
 */
@Composable
fun rememberDeleter(done: () -> Unit): (List<Screenshot>) -> Unit {
    val context = LocalContext.current
    val app = context.app
    val repo = app.repository
    val systemDelete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        Work.scanNow(context)
        done()
    }
    return { chosen ->
        app.scope.launch {
            val (own, media) = chosen.partition { it.imported }
            own.forEach { s -> withContext(Dispatchers.IO) { Uri.parse(s.uri).path?.let { File(it).delete() } }; repo.shots.hide(listOf(s.id)) }
            val uris = media.map { Uri.parse(it.uri) }
            if (uris.isEmpty()) done()
            else if (Build.VERSION.SDK_INT >= 30) {
                systemDelete.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender).build())
            } else {
                try {
                    uris.forEach { context.contentResolver.delete(it, null, null) }
                    Work.scanNow(context)
                    done()
                } catch (e: SecurityException) {
                    if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) {
                        toast(app, "Allow access, then delete again")
                        systemDelete.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                    } else toast(app, "Android did not allow deleting these files")
                }
            }
        }
    }
}
