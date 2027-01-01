package de.mm20.launcher2.ui.media.music
import de.mm20.launcher2.ui.component.MediaShimmerBox
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Skeleton of the Music home page while the library loads */
@Composable
fun MusicHomeSkeleton(reduce: Boolean) {
    val loadingLabel = stringResource(I18nR.string.mrtv_music_loading)
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics { contentDescription = loadingLabel; liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(4) { MediaShimmerBox(Modifier.size(width = 72.dp, height = 36.dp), reduce, RoundedCornerShape(18.dp)) }
        }
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { MediaShimmerBox(Modifier.weight(1f).aspectRatio(1f), reduce, RoundedCornerShape(20.dp)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { MediaShimmerBox(Modifier.size(148.dp), reduce, RoundedCornerShape(20.dp)) }
        }
    }
}

/** Empty state: big tinted icon, a title and an optional line */
@Composable
fun MusicEmptyState(title: String, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(32.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(BaseR.drawable.music_note_48px), contentDescription = null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Three bouncing bars; frozen when [animate] is false */
@Composable
fun EqualizerGlyph(color: Color, animate: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val a = if (animate) t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "eqA").value else 0.7f
    val b = if (animate) t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(540, easing = LinearEasing), RepeatMode.Reverse), label = "eqB").value else 0.4f
    val c = if (animate) t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse), label = "eqC").value else 1f
    Box(
        modifier.size(18.dp).drawBehind {
            val barW = size.width / 5f
            listOf(a, b, c).forEachIndexed { i, h ->
                val bh = size.height * h
                drawRoundRect(color, Offset(i * 2 * barW, size.height - bh), Size(barW, bh), CornerRadius(barW / 2))
            }
        },
    )
}
