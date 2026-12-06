package app.snapmind.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.snapmind.core.DataSource

object NoteColors {
    val names = listOf("Default", "Red", "Orange", "Yellow", "Green", "Blue", "Purple")
    private val tints = listOf(null, Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFFFFF176), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFBA68C8))
    /** A soft tint that stays readable on light and dark surfaces. */
    fun tint(index: Int): Color? = tints.getOrNull(index)?.copy(alpha = 0.30f)
}

val Accents = listOf("System", "Indigo", "Teal", "Green", "Orange", "Rose")
val AccentColors = listOf(Color.Unspecified, Color(0xFF4B3CB5), Color(0xFF00796B), Color(0xFF2E7D32), Color(0xFFE65100), Color(0xFFC2185B))

/** A pulsing placeholder shown while data loads. Static when animations are reduced. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, height: Dp = 80.dp) {
    val reduce = appContext().settings.current.reduceAnimations
    val alpha = if (reduce) 0.5f else {
        val t = rememberInfiniteTransition(label = "skeleton")
        val a by t.animateFloat(0.3f, 0.7f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
        a
    }
    Box(modifier.fillMaxWidth().height(height).alpha(alpha).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)))
}

@Composable
fun SkeletonList(count: Int = 5) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { repeat(count) { Skeleton() } }
}

/** Where the data came from, so generated content can be reviewed. */
@Composable
fun SourceBadge(source: String, modifier: Modifier = Modifier) {
    val s = DataSource.from(source)
    Text(
        when (s) { DataSource.USER -> "You"; DataSource.OCR -> "OCR · verify"; DataSource.AI -> "AI · verify"; DataSource.IMPORTED -> "Imported" },
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier,
    )
}
