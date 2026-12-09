package app.snapmind.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.SensitiveData
import app.snapmind.data.EditProject
import app.snapmind.data.Screenshot
import app.snapmind.editor.EditOp
import app.snapmind.editor.EditProjects
import app.snapmind.editor.Renderer
import app.snapmind.editor.Tool
import app.snapmind.processing.Images
import app.snapmind.processing.Recognition
import app.snapmind.processing.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val inks = listOf("Red" to Color(0xFFE53935), "Yellow" to Color(0xFFFFEB3B), "Green" to Color(0xFF43A047), "Blue" to Color(0xFF1E88E5), "Black" to Color.Black, "White" to Color.White)

private class Loaded(val shot: Screenshot, val original: Bitmap)

@Composable
fun EditorScreen(nav: NavHostController, shotId: Long) {
    val app = appContext()
    val repo = app.repository
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var ops by remember { mutableStateOf(emptyList<EditOp>()) }
    var redo by remember { mutableStateOf(emptyList<EditOp>()) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var tool by remember { mutableStateOf(Tool.PEN) }
    var group by remember { mutableStateOf(ToolGroup.MARKUP) }
    var ink by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf(emptyList<Float>()) }
    var textAt by remember { mutableStateOf<List<Float>?>(null) }
    var dialog by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(emptyList<EditOp>()) }

    LaunchedEffect(shotId) {
        val shot = repo.shots.get(shotId)
        if (shot == null) { error = "Screenshot not found"; return@LaunchedEffect }
        try {
            val bitmap = withContext(Dispatchers.IO) { Images.decode(app, Uri.parse(shot.uri), 4096) }
            val project = repo.shots.project(shotId)
            if (project != null) ops = EditProjects.decode(project.ops)
            saved = ops
            loaded = Loaded(shot, bitmap)
        } catch (e: java.io.IOException) {
            error = e.message ?: "The image could not be opened"
        } catch (e: org.json.JSONException) {
            error = "The saved edit project is damaged"
        } catch (e: OutOfMemoryError) {
            error = "This image is too large to edit on this device"
        }
    }
    LaunchedEffect(loaded, ops) {
        val source = loaded?.original ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) { Renderer.render(source, ops) }
        draft = emptyList()
    }

    fun push(op: EditOp) { ops = ops + op; redo = emptyList() }

    fun persist() {
        val encoded = EditProjects.encode(ops)
        saved = ops
        app.scope.launch { repo.shots.putProject(EditProject(shotId, encoded, System.currentTimeMillis())) }
    }

    fun export(jpeg: Boolean, quality: Int, scale: Float) {
        val image = preview ?: return
        persist()
        app.scope.launch {
            val message = try {
                withContext(Dispatchers.Default) {
                    val out = if (scale == 1f) image else Bitmap.createScaledBitmap(image, (image.width * scale).toInt().coerceAtLeast(1), (image.height * scale).toInt().coerceAtLeast(1), true)
                    Images.saveNew(app, out, "Edited", jpeg, quality)
                }
                Work.scanNow(app)
                "Saved a copy to Pictures/SnapMind. The original is unchanged."
            } catch (e: java.io.IOException) {
                e.message ?: "Saving failed"
            }
            toast(app, message)
        }
    }

    fun redactSensitive() {
        app.scope.launch {
            val result = repo.shots.ocr(shotId)
            if (result == null) { toast(app, "Text has not been read yet"); return@launch }
            val found = Recognition.parseBoxes(result.boxes).filter { SensitiveData.find(it.text).isNotEmpty() }
            // OCR positions refer to the untouched image, so these go before any crop or rotation.
            val added = found.map { EditOp(Tool.REDACT, listOf(it.left - 0.005f, it.top - 0.002f, it.right + 0.005f, it.bottom + 0.002f)) }
            ops = added + ops.filterNot { it in added }
            redo = emptyList()
            toast(app, if (found.isEmpty()) "Nothing sensitive was recognised. Check by eye." else "Covered ${found.size} line(s). Detection can miss things, so check before sharing.")
        }
    }

    BackHandler(enabled = ops != saved) { dialog = "leave" }

    Page(
        "Edit",
        back = { if (ops != saved) dialog = "leave" else nav.popBackStack() },
        actions = {
            IconButton(enabled = ops.isNotEmpty(), onClick = { redo = redo + ops.last(); ops = ops.dropLast(1) }) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
            IconButton(enabled = redo.isNotEmpty(), onClick = { ops = ops + redo.last(); redo = redo.dropLast(1) }) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
            IconButton(enabled = preview != null, onClick = { dialog = "save" }) { Icon(Icons.Filled.Save, "Save") }
        },
    ) { modifier ->
        val image = preview
        Column(modifier) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                if (image == null) Empty(error ?: "Opening…")
                else {
                    val ratio = image.width.toFloat() / image.height
                    val fitsByHeight = maxWidth / maxHeight > ratio
                    Box(Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = fitsByHeight)) {
                        Image(image.asImageBitmap(), "Image being edited", Modifier.fillMaxSize())
                        Canvas(
                            Modifier.fillMaxSize().pointerInput(tool, ink) {
                                awaitEachGesture {
                                    fun at(o: Offset) = listOf((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                                    val down = awaitFirstDown()
                                    val freehand = tool == Tool.PEN || tool == Tool.HIGHLIGHT
                                    var points = at(down.position)
                                    var pressed = true
                                    while (pressed) {
                                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        pressed = change.pressed
                                        points = if (freehand) points + at(change.position) else points.take(2) + at(change.position)
                                        if (tool != Tool.TEXT && tool != Tool.ROTATE) draft = points
                                        change.consume()
                                    }
                                    when (tool) {
                                        Tool.TEXT -> textAt = points.take(2)
                                        Tool.ROTATE -> Unit
                                        else -> if (points.size >= 4) push(EditOp(tool, points, inks[ink].second.toArgb()))
                                    }
                                }
                            },
                        ) {
                            if (draft.size >= 4) {
                                val color = inks[ink].second
                                val points = (0 until draft.size / 2).map { Offset(draft[it * 2] * size.width, draft[it * 2 + 1] * size.height) }
                                if (tool == Tool.PEN || tool == Tool.HIGHLIGHT) points.zipWithNext().forEach { (a, b) -> drawLine(color, a, b, 6f) }
                                else if (tool == Tool.LINE || tool == Tool.ARROW) drawLine(color, points.first(), points.last(), 6f)
                                else {
                                    val a = points.first()
                                    val b = points.last()
                                    drawRect(color, Offset(minOf(a.x, b.x), minOf(a.y, b.y)), Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y)), style = Stroke(4f))
                                }
                            }
                        }
                    }
                }
            }
            ToolDock(
                group = group, tool = tool, ink = ink,
                onGroup = { g -> group = g; tool = g.tools.first() },
                onTool = { t -> if (t == Tool.ROTATE) push(EditOp(Tool.ROTATE)) else tool = t },
                onInk = { ink = it },
                onAutoCrop = {
                    val current = preview
                    if (current != null) app.scope.launch {
                        val op = withContext(Dispatchers.Default) { Renderer.autoCrop(current) }
                        if (op == null) toast(app, "No plain border found") else push(op)
                    }
                },
                onCoverSensitive = { redactSensitive() },
                onClear = { ops = emptyList(); redo = emptyList() },
                onCreateHelp = { nav.navigate("gallery") { popUpTo("gallery") } ; toast(app, "Select screenshots, then choose Stitch, Collage or PDF") },
                hasEdits = ops.isNotEmpty(),
            )
        }
    }
    textAt?.let { at -> TextPrompt("Add text", onDismiss = { textAt = null }) { push(EditOp(Tool.TEXT, at, inks[ink].second.toArgb(), text = it)) } }
    when (dialog) {
        "save" -> Choose(
            "Save",
            listOf(
                "Save edited copy" to { dialog = "copy" },
                "Save as editable project" to { persist(); toast(app, "Project saved. Reopen the editor to continue."); dialog = "" },
                "Discard changes" to { ops = saved; redo = emptyList(); dialog = "" },
            ),
            { dialog = "" },
            footer = { Text("A copy is a new picture in Pictures/SnapMind. An editable project keeps your edits so you can change them later. The original is never overwritten.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = androidx.compose.material3.MaterialTheme.typography.bodySmall) },
        )
        "copy" -> Choose(
            "Format",
            listOf(
                "PNG, full quality" to { export(false, 100, 1f) },
                "JPEG, high quality" to { export(true, 92, 1f) },
                "JPEG, small file" to { export(true, 65, 1f) },
                "JPEG, half size" to { export(true, 85, 0.5f) },
            ),
            { dialog = "" },
        )
        "leave" -> Choose(
            "Unsaved edits",
            listOf("Save as editable project" to { persist(); nav.popBackStack(); Unit }, "Save edited copy" to { dialog = "copy" }, "Discard changes" to { nav.popBackStack(); Unit }),
            { dialog = "" },
        )
    }
}

enum class ToolGroup(val label: String, val tools: List<Tool>) {
    MARKUP("Markup", listOf(Tool.PEN, Tool.HIGHLIGHT, Tool.ARROW, Tool.LINE, Tool.BOX, Tool.OVAL, Tool.TEXT)),
    PRIVACY("Privacy", listOf(Tool.BLUR, Tool.PIXELATE, Tool.REDACT)),
    ADJUST("Adjust", listOf(Tool.CROP, Tool.ROTATE)),
    CREATE("Create", emptyList()),
}

/** Four groups; the chosen group opens one compact row of its tools. Nothing else is on screen. */
@Composable
internal fun ToolDock(
    group: ToolGroup, tool: Tool, ink: Int, onGroup: (ToolGroup) -> Unit, onTool: (Tool) -> Unit, onInk: (Int) -> Unit,
    onAutoCrop: () -> Unit, onCoverSensitive: () -> Unit, onClear: () -> Unit, onCreateHelp: () -> Unit, hasEdits: Boolean,
) {
    androidx.compose.material3.Surface(Modifier.fillMaxWidth().navigationBarsPadding(), color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh, shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.animation.AnimatedContent(group, label = "tools") { g ->
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (g) {
                        ToolGroup.MARKUP -> {
                            g.tools.forEach { t -> FilterChip(selected = tool == t, onClick = { onTool(t) }, label = { Text(t.label) }) }
                            Spacer(Modifier.width(8.dp))
                            inks.forEachIndexed { i, (name, color) ->
                                Box(Modifier.size(if (i == ink) 36.dp else 28.dp).clip(CircleShape).background(color).semantics { contentDescription = "$name ink" }.clickable { onInk(i) })
                            }
                        }
                        ToolGroup.PRIVACY -> {
                            g.tools.forEach { t -> FilterChip(selected = tool == t, onClick = { onTool(t) }, label = { Text(t.label) }) }
                            androidx.compose.material3.AssistChip(onClick = onCoverSensitive, label = { Text("Cover sensitive text") })
                        }
                        ToolGroup.ADJUST -> {
                            FilterChip(selected = tool == Tool.CROP, onClick = { onTool(Tool.CROP) }, label = { Text("Crop") })
                            androidx.compose.material3.AssistChip(onClick = onAutoCrop, label = { Text("Auto-crop") })
                            androidx.compose.material3.AssistChip(onClick = { onTool(Tool.ROTATE) }, label = { Text("Rotate") })
                        }
                        ToolGroup.CREATE -> {
                            androidx.compose.material3.AssistChip(onClick = onCreateHelp, label = { Text("Stitch, collage or PDF: choose screenshots in Gallery") })
                        }
                    }
                    if (hasEdits) androidx.compose.material3.TextButton(onClick = onClear) { Text("Remove all edits") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToolGroup.entries.forEach { g ->
                    val on = g == group
                    Column(
                        Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                            .background(if (on) androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .clickable { onGroup(g) }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { Text(g.label, style = androidx.compose.material3.MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
}
