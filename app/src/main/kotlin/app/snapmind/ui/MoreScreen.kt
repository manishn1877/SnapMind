package app.snapmind.ui

import androidx.compose.material.icons.filled.EditNote
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController

private data class MoreItem(val route: String, val title: String, val hint: String, val icon: ImageVector)

/** Everything that is not a daily action, in one short list. */
@Composable
fun MoreScreen(nav: NavHostController) {
    val items = listOf(
        MoreItem("mynotes", "My notes", "Notes you write or ask for", Icons.Filled.EditNote),
        MoreItem("watchlist", "Watch lists", "Progress, ratings and titles to confirm", Icons.Filled.Checklist),
        MoreItem("collections", "Collections", "Albums you make", Icons.Filled.Collections),
        MoreItem("links", "Links", "Web addresses found in screenshots", Icons.Filled.Link),
        MoreItem("reminders", "Reminders", "Things to look at later", Icons.Filled.Notifications),
        MoreItem("duplicates", "Similar images", "Find and clear near-copies", Icons.Filled.ContentCopy),
        MoreItem("updates", "Updates", "Check for a new version", Icons.Filled.SystemUpdate),
        MoreItem("settings", "Settings", "Notes, privacy, look and feel", Icons.Filled.Settings),
    )
    Page("More") { modifier ->
        LazyColumn(modifier.padding(horizontal = 12.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            items(items.size) { i ->
                val m = items[i]
                Surface(Modifier.clip(RoundedCornerShape(20.dp)).clickable { nav.navigate(m.route) }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, border = glassBorder()) {
                    ListItem(
                        headlineContent = { Text(m.title) }, supportingContent = { Text(m.hint) },
                        leadingContent = { Icon(m.icon, null, tint = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
        }
    }
}
