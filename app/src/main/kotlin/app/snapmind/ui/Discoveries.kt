package app.snapmind.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.snapmind.core.MediaKind
import app.snapmind.data.DiscoveryChoice
import app.snapmind.data.Screenshot
import app.snapmind.data.Suggestion
import kotlinx.coroutines.launch

private fun suggestedChoice(d: Suggestion) = when (MediaKind.from(d.kind)) {
    MediaKind.ANIME -> DiscoveryChoice.ANIME
    MediaKind.TV, MediaKind.WEB_SERIES -> DiscoveryChoice.TV
    else -> DiscoveryChoice.MOVIE
}

private fun confidenceLabel(c: Double) = when { c >= 0.8 -> "Very likely"; c >= 0.55 -> "Likely"; else -> "Not sure" }

/**
 * Titles SnapMind found but did not file by itself. Tap one of four choices on a card, or press and hold a
 * card and drag it onto a category at the top.
 */
@Composable
fun DiscoveryInbox(nav: androidx.navigation.NavHostController, items: List<Suggestion>) {
    val app = appContext()
    val repo = app.repository
    val prefs by live(app.settings.current) { app.settings.prefs }
    val shots by live(emptyList<Screenshot>()) { repo.shots.visible() }
    val byId = remember(shots) { shots.associateBy { it.id } }
    val zones = remember { mutableStateMapOf<DiscoveryChoice, Rect>() }
    var hover by remember { mutableStateOf<DiscoveryChoice?>(null) }
    var wordFor by remember { mutableStateOf<Suggestion?>(null) }

    fun choose(d: Suggestion, c: DiscoveryChoice) {
        if (c == DiscoveryChoice.WORD) { wordFor = d; return }
        app.scope.launch { repo.chooseDiscovery(d.id, c); toast(app, "Saved to ${c.label}") }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiscoveryChoice.entries.forEach { c ->
                val on = hover == c
                val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer, label = "zone")
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp)).background(bg)
                        .onGloballyPositioned { zones[c] = it.boundsInRoot() },
                    contentAlignment = Alignment.Center,
                ) { Text(if (c == DiscoveryChoice.WORD) "Word" else c.label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1) }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.id }) { d ->
                var drag by remember(d.id) { mutableStateOf(Offset.Zero) }
                var cardBounds by remember(d.id) { mutableStateOf(Rect.Zero) }
                var dragging by remember(d.id) { mutableStateOf(false) }
                val suggested = suggestedChoice(d)
                Card(
                    Modifier.fillMaxWidth()
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationX = drag.x; translationY = drag.y; scaleX = if (dragging) 1.03f else 1f; scaleY = if (dragging) 1.03f else 1f }
                        .onGloballyPositioned { cardBounds = it.boundsInRoot() }
                        .pointerInput(d.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragging = true },
                                onDrag = { change, amount ->
                                    change.consume(); drag += amount
                                    val centre = cardBounds.center
                                    hover = zones.entries.firstOrNull { it.value.contains(centre) }?.key
                                },
                                onDragEnd = {
                                    val target = zones.entries.firstOrNull { it.value.contains(cardBounds.center) }?.key
                                    dragging = false; drag = Offset.Zero; hover = null
                                    if (target != null) choose(d, target)
                                },
                                onDragCancel = { dragging = false; drag = Offset.Zero; hover = null },
                            )
                        },
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            byId[d.screenshotId]?.let { s ->
                                Thumbnail(s, Modifier.size(width = 56.dp, height = 78.dp).clip(RoundedCornerShape(12.dp)).clickable { nav.openShot(s.id, listOf(s.id)) }, 160)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(d.label, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                                Text("${confidenceLabel(d.confidence)} · looks like ${suggested.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (d.reason == "SIMILAR") Text("Similar to a title you already saved", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { app.scope.launch { repo.dismissDiscovery(d.id) } }) { Icon(Icons.Filled.Close, "Dismiss ${d.label}") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DiscoveryChoice.entries.forEach { c ->
                                FilledTonalButton(
                                    onClick = { choose(d, c) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp),
                                    colors = if (c == suggested) androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(),
                                ) { Text(if (c == DiscoveryChoice.WORD) "Word" else c.label.substringBefore(' '), maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
            }
        }
    }
    wordFor?.let { d ->
        TextPrompt("Meaning of \"${d.label}\"", label = "Meaning", multiline = true, onDismiss = { wordFor = null }) { meaning ->
            app.scope.launch { toast(app, repo.chooseDiscovery(d.id, DiscoveryChoice.WORD, meaning)) }
        }
    }
}
