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
import androidx.compose.runtime.remember
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import app.snapmind.core.Noise
import app.snapmind.core.Summary
import app.snapmind.data.OcrResult
import app.snapmind.lookup.LookupWorker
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
    NOTES("My notes", emptySet()),
    ANIME("Anime", setOf(MediaKind.ANIME)),
    MOVIES("Movies", setOf(MediaKind.MOVIE, MediaKind.DOCUMENTARY)),
    SHOWS("Shows", setOf(MediaKind.TV, MediaKind.WEB_SERIES)),
    WORDS("Words", emptySet()),
    OTHERS("Others", emptySet()),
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
            Card(Modifier.fillMaxWidth().clickable { nav.navigate("title/${t.id}") }, shape = RoundedCornerShape(16.dp), border = glassBorder()) {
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

/** Screenshots with text that is none of anime, movies, shows or words, each with the gist of it. */
@Composable
fun OtherList(nav: NavHostController) {
    val repo = appContext().repository
    val shots by live<List<Screenshot>?>(null) { repo.shots.visible() }
    val texts by live(emptyList<OcrResult>()) { repo.shots.observeAllOcr() }
    val titled by live(emptyList<TitleScreenshot>()) { repo.watch.observeAttachments() }
    val loaded = shots
    if (loaded == null) { SkeletonList(); return }
    val byShot = texts.associateBy { it.screenshotId }
    val filed = titled.mapTo(HashSet()) { it.screenshotId }
    val rows = remember(loaded, texts, titled) {
        loaded.filter { it.id !in filed }.mapNotNull { shot ->
            val gist = Summary.brief(Noise.content(byShot[shot.id]?.text?.lines().orEmpty()).take(8))
            if (gist.isBlank()) null else shot to gist
        }
    }
    if (rows.isEmpty()) { Empty("Nothing else yet. Screenshots with text that is not a title or a word appear here."); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(rows, key = { it.first.id }) { (shot, gist) ->
            Card(Modifier.fillMaxWidth().clickable { nav.openShot(shot.id, rows.map { it.first.id }) }, shape = RoundedCornerShape(16.dp), border = glassBorder()) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Thumbnail(shot, Modifier.size(width = 56.dp, height = 84.dp).clip(RoundedCornerShape(10.dp)), 200)
                    Text(gist, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** One-time question before anything is looked up online. */
@Composable
fun LookupCard() {
    val app = appContext()
    val prefs by live(app.settings.current) { app.settings.prefs }
    if (prefs.lookup.isNotEmpty()) return
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(16.dp), border = glassBorder()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Check titles and words online?", style = MaterialTheme.typography.titleMedium)
            Text("Free. Anime, movies and shows are saved once a name is found on Wikipedia, AniList or TVmaze. Only possible names and single words are sent, never images.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { app.settings.update { it.copy(lookup = "on") }; LookupWorker.enqueue(app) }) { Text("Turn on") }
                TextButton(onClick = { app.settings.update { it.copy(lookup = "off") } }) { Text("Not now") }
            }
        }
    }
}
