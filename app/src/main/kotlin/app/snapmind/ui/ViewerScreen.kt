package app.snapmind.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.Category
import app.snapmind.data.Link
import app.snapmind.data.Note
import app.snapmind.data.OcrResult
import app.snapmind.data.OcrState
import app.snapmind.data.TextCorrection
import app.snapmind.data.Reminder
import app.snapmind.data.Screenshot
import app.snapmind.data.Tag
import app.snapmind.overlay.BubbleService
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.launch

@Composable
private fun ZoomableImage(shot: Screenshot) {
    var scale by remember(shot.id) { mutableFloatStateOf(1f) }
    var offset by remember(shot.id) { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().pointerInput(shot.id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    // One finger at normal size is left to the pager.
                    if (event.changes.size > 1 || scale > 1f) {
                        scale = (scale * event.calculateZoom()).coerceIn(1f, 8f)
                        offset = if (scale == 1f) Offset.Zero else {
                            val limitX = size.width * (scale - 1) / 2
                            val limitY = size.height * (scale - 1) / 2
                            val moved = offset + event.calculatePan()
                            Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
                        }
                        event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(Uri.parse(shot.uri)).size(Size(2160, 4096)).build(),
            contentDescription = shot.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        )
    }
}

@Composable
fun ViewerScreen(nav: NavHostController, startId: Long) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
    val all by live<List<Screenshot>?>(null) { repo.shots.visible() }
    val loaded = all
    if (loaded == null) {
        Page("Screenshot", back = { nav.popBackStack() }) { Empty("Loading…", it) }
        return
    }
    val byId = loaded.associateBy { it.id }
    val session = remember(startId) { ViewerSession.ids.takeIf { startId in it } }
    val list = session?.mapNotNull(byId::get) ?: loaded
    val start = list.indexOfFirst { it.id == startId }
    if (list.isEmpty() || start < 0) {
        Page("Screenshot", back = { nav.popBackStack() }) { Empty("This screenshot is no longer available.", it) }
        return
    }
    val pager = rememberPagerState(initialPage = start) { list.size }
    val shot = list[pager.currentPage.coerceIn(0, list.lastIndex)]
    var details by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val delete = rememberDeleter {}
    LaunchedEffect(shot.id) { repo.shots.viewed(shot.id, System.currentTimeMillis()) }

    Page(
        "${pager.currentPage + 1} of ${list.size}",
        back = { nav.popBackStack() },
        actions = {
            IconButton(onClick = { app.scope.launch { repo.shots.setFavorite(listOf(shot.id), !shot.favorite) } }) {
                Icon(if (shot.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite")
            }
        },
        bottom = {
            androidx.compose.material3.NavigationBar {
                listOf(
                    Triple("Share", Icons.Filled.Share, { app.scope.launch { shareShots(context, listOf(shot)) }; Unit }),
                    Triple("Edit", Icons.Filled.Edit, { nav.navigate("editor/${shot.id}") }),
                    Triple("Text", Icons.Filled.TextFields, { selecting = true }),
                    Triple("Read", Icons.Filled.MenuBook, { nav.navigate("reader/${shot.id}") }),
                    Triple("Info", Icons.Filled.Info, { details = true }),
                    Triple("Delete", Icons.Filled.Delete, { deleting = true }),
                ).forEach { (label, icon, action) ->
                    NavigationBarItem(false, action, icon = { Icon(icon, null) }, label = { Text(label, maxLines = 1) })
                }
            }
        },
    ) { modifier ->
        HorizontalPager(pager, modifier.background(Color.Black), key = { list.getOrNull(it)?.id ?: -1L }) { page ->
            list.getOrNull(page)?.let { ZoomableImage(it) }
        }
    }
    if (selecting) androidx.compose.ui.window.Dialog(onDismissRequest = { selecting = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { TextSelectLayer(nav, shot) { selecting = false } }
    if (deleting) Confirm("Delete this image?", if (shot.imported) "This deletes SnapMind's copy only. The picture you imported it from stays on your phone." else "It is removed from your phone, including the gallery app. This cannot be undone.", "Delete", { deleting = false }) { delete(listOf(shot)) }
    if (details) ModalBottomSheet(onDismissRequest = { details = false }) { Details(nav, shot) { details = false } }
}

@Composable
private fun Details(nav: NavHostController, shot: Screenshot, close: () -> Unit) {
    val context = LocalContext.current
    val app = appContext()
    val repo = app.repository
    val ocr by live<OcrResult?>(null, shot.id) { repo.shots.observeOcr(shot.id) }
    val correction by live<TextCorrection?>(null, shot.id) { repo.shots.observeCorrection(shot.id) }
    val recognised = correction?.text ?: ocr?.text
    val tags by live(emptyList<Tag>(), shot.id) { repo.organize.observeTags(shot.id) }
    val links by live(emptyList<Link>(), shot.id) { repo.links.forScreenshot(shot.id) }
    val notes by live(emptyList<Note>(), shot.id) { repo.notes.observeForScreenshot(shot.id) }
    val titles by live(emptyList(), shot.id) { repo.watch.forScreenshot(shot.id) }
    var link by remember { mutableStateOf<Link?>(null) }
    var dialog by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        ListItem(headlineContent = { Text(shot.displayName) }, supportingContent = {
            Text(
                formatDate(shot.dateAdded) + (shot.sourceApp?.let { " · $it" } ?: "") +
                    (if (shot.width > 0) "\n${shot.width} × ${shot.height}" else "") + " · " + android.text.format.Formatter.formatShortFileSize(context, shot.sizeBytes) +
                    "\nText: " + (if (correction != null) "corrected by you" else if (shot.ocrState == OcrState.FAILED) "could not be read" else if (ocr == null) "not read yet" else if (ocr?.text.isNullOrBlank()) "none found" else "read"),
            )
        })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { app.scope.launch { toast(app, noteFor(app, shot.id)) } }, label = { Text("Make note") })
            AssistChip(onClick = { dialog = "collection" }, label = { Text("Collection") })
            AssistChip(onClick = { dialog = "tag" }, label = { Text("Tag") })
            AssistChip(onClick = { dialog = "category" }, label = { Text(Category.from(shot.category).label) })
            AssistChip(onClick = { dialog = "remind" }, label = { Text("Remind me") })
            if (android.provider.Settings.canDrawOverlays(context)) AssistChip(onClick = {
                context.startForegroundService(Intent(context, BubbleService::class.java).putExtra(MainActivity.EXTRA_SHOT, shot.id))
                close()
            }, label = { Text("Bubble") })
        }
        if (tags.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach { t -> InputChip(selected = false, onClick = { app.scope.launch { repo.removeTag(shot.id, t.id) } }, label = { Text("#${t.name}  ✕") }) }
            }
        }
        shot.sourceUrl?.let { SectionTitle("Shared with link"); Text(it, Modifier.padding(horizontal = 16.dp)) }
        if (links.isNotEmpty()) {
            SectionTitle("Links")
            links.forEach { l -> ListItem(headlineContent = { Text(l.value) }, supportingContent = { Text(l.domain ?: l.type.lowercase()) }, modifier = Modifier.clickable { link = l }) }
        }
        if (notes.isNotEmpty() || titles.isNotEmpty()) {
            SectionTitle("Used in")
            notes.forEach { n -> ListItem(headlineContent = { Text(n.title) }, supportingContent = { Text("Note") }, modifier = Modifier.clickable { close(); nav.navigate("note/${n.id}") }) }
            titles.forEach { t -> ListItem(headlineContent = { Text(t.title) }, supportingContent = { Text("Watchlist") }, modifier = Modifier.clickable { close(); nav.navigate("title/${t.id}") }) }
        }
        var showText by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().clickable { showText = !showText }.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle(if (showText) "Recognised text  ▾" else "Recognised text  ▸") }
            if (showText) recognised?.let { r -> TextButton(onClick = { copyText(context, r) }) { Text("Copy") } }
        }
        androidx.compose.animation.AnimatedVisibility(showText) {
            SelectionContainer {
                Text(recognised?.ifBlank { "No text found." } ?: "Not read yet.", Modifier.padding(horizontal = 16.dp))
            }
        }
    }
    link?.let { LinkDialog(it) { link = null } }
    when (dialog) {
        "collection" -> CollectionPicker(listOf(shot.id)) { dialog = "" }
        "tag" -> TextPrompt("Add tag", label = "Tag", onDismiss = { dialog = "" }) { app.scope.launch { repo.addTag(shot.id, it) } }
        "category" -> Choose("Category", Category.entries.map { c -> c.label to { app.scope.launch { repo.setCategory(shot.id, c) }; Unit } }, { dialog = "" })
        "remind" -> RemindDialog(Reminder(title = "Look at ${shot.displayName}", screenshotId = shot.id, dueAt = 0)) { dialog = "" }
    }
}
