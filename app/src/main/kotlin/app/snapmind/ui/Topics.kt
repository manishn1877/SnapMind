package app.snapmind.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.core.MediaKind
import app.snapmind.core.WatchStatus
import app.snapmind.data.MediaTitle
import app.snapmind.data.Screenshot
import app.snapmind.data.TitleScreenshot

/** The topic tabs in Notes. The first tab holds ordinary notes. */
enum class NotesTopic(val label: String, val kinds: Set<MediaKind>) {
    NOTES("All notes", emptySet()),
    ANIME("Anime", setOf(MediaKind.ANIME)),
    MOVIES("Movies", setOf(MediaKind.MOVIE, MediaKind.DOCUMENTARY)),
    SHOWS("Shows", setOf(MediaKind.TV, MediaKind.WEB_SERIES)),
    WORDS("Words", emptySet()),
}

/** Everything SnapMind found about one topic, newest first, each with its short note and screenshot. */
@Composable
fun TopicList(nav: NavHostController, topic: NotesTopic) {
    val repo = appContext().repository
    val titles by live<List<MediaTitle>?>(null) { repo.watch.observeAll() }
    val attachments by live(emptyList<TitleScreenshot>()) { repo.watch.observeAttachments() }
    val shots by live(emptyList<Screenshot>()) { repo.shots.visible() }
    val loaded = titles
    if (loaded == null) { SkeletonList(); return }
    val shown = loaded.filter { MediaKind.from(it.kind) in topic.kinds }.sortedByDescending { it.createdAt }
    if (shown.isEmpty()) {
        Empty("No ${topic.label.lowercase()} yet. Screenshot a post or comment that names one and it appears here.")
        return
    }
    val byId = shots.associateBy { it.id }
    val first = attachments.groupBy({ it.titleId }, { it.screenshotId })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(shown, key = { it.id }) { t ->
            val shot = first[t.id].orEmpty().firstNotNullOfOrNull { byId[it] }
            Card(Modifier.fillMaxWidth().clickable { nav.navigate("title/${t.id}") }, shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (shot != null) Thumbnail(shot, Modifier.size(width = 56.dp, height = 84.dp).clip(RoundedCornerShape(10.dp)), 200)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (t.notes.isNotBlank()) Text(t.notes, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        val status = WatchStatus.from(t.status)
                        if (status != WatchStatus.PLANNED) Text(status.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
