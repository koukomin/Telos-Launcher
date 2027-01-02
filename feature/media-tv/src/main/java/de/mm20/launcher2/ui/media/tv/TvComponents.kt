package de.mm20.launcher2.ui.media.tv
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.i18n.R as I18nR

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import de.mm20.launcher2.comms.tv.TvChannel
import de.mm20.launcher2.comms.tv.TvLogoFallbacks
import de.mm20.launcher2.comms.tv.TvProgrammes

/** Actions of the long-press menu of a channel; null entries are not shown */
class TvCardActions(
    val onFavorite: (Boolean) -> Unit,
    val onShare: () -> Unit,
    val onEdit: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
    val onMoveBefore: (() -> Unit)? = null,
    val onMoveAfter: (() -> Unit)? = null,
)

/**
 * What the channel cards need besides the channel: the programme guide lookup, a key that changes when the
 * guide or the minute changed (so remembered values are recomputed), and the URLs of streams that fail.
 */
class TvCardInfo(
    val key: Any = 0,
    val nowNext: (String) -> TvProgrammes? = { null },
    val badUrls: Set<String> = emptySet(),
)

val LocalTvCardInfo = compositionLocalOf { TvCardInfo() }

/** Rounded tile with the channel logo; the first letter of the name when there is no logo or it fails to load */
@Composable
fun TvLogo(channel: TvChannel, modifier: Modifier = Modifier, corner: Dp = 12.dp, plate: Boolean = true) {
    val context = LocalContext.current
    val candidates = remember(channel.id, channel.logoUrl, channel.name) {
        TvLogoFallbacks.candidates(channel.name, channel.id, channel.logoUrl)
    }
    var candidateIndex by remember(candidates) { mutableStateOf(0) }
    val resolved = candidates.getOrNull(candidateIndex)
    // Plate follows the actual artwork: light/white logos get a dark plate,
    // dark logos a light one. URL heuristics only seed the first frame.
    var lightArtwork by remember(resolved) { mutableStateOf<Boolean?>(null) }
    val darkPlate = lightArtwork ?: TvLogoFallbacks.needsDarkPlate(resolved)
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            // Preserve the brand artwork's contrast, but keep the letter fallback themed.
            .then(
                when {
                    resolved == null && plate -> Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    darkPlate -> Modifier.background(TvLogoPalette.DarkPlate)
                    plate -> Modifier.background(TvLogoPalette.LightPlate)
                    else -> Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (resolved == null) {
            Text(
                channel.name.trim().take(1).uppercase(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val request = remember(resolved) {
                ImageRequest.Builder(context)
                    .data(resolved)
                    .size(384)
                    // Artwork contrast sampling needs CPU-readable pixels.
                    .allowHardware(false)
                    .memoryCacheKey(resolved)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = {
                    if (candidates.getOrNull(candidateIndex) == resolved) candidateIndex++
                },
                onSuccess = { state ->
                    val bitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
                    if (bitmap != null && lightArtwork == null) {
                        lightArtwork = logoArtworkIsLight(bitmap)
                    }
                },
                modifier = Modifier.fillMaxSize().padding(horizontal = if (plate) 12.dp else 2.dp, vertical = if (plate) 8.dp else 2.dp),
            )
        }
    }
}

/** Three bars that move while the channel plays (still when animations are reduced) */
@Composable
fun TvEqualizer(reduceAnimations: Boolean, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onPrimary
    Row(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val transition = if (reduceAnimations) null else rememberInfiniteTransition(label = "tvEq")
        for (i in 0 until 3) {
            val fraction = if (transition == null) 0.3f + 0.25f * i else {
                val f by transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(420 + i * 140, easing = LinearEasing), RepeatMode.Reverse),
                    label = "tvEqBar$i",
                )
                f
            }
            Box(Modifier.width(3.dp).fillMaxHeight(fraction).background(color))
        }
    }
}

val TvTileWidth = 112.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvChannelCard(
    channel: TvChannel,
    playing: Boolean,
    favorite: Boolean,
    reduceAnimations: Boolean,
    actions: TvCardActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    logoHeight: Dp = 72.dp,
) {
    var menu by remember { mutableStateOf(false) }
    val playingLabel = stringResource(I18nR.string.mrtv_tv_channel_playing)
    val offlineLabel = stringResource(I18nR.string.mrtv_tv_channel_offline)
    val optionsLabel = stringResource(I18nR.string.mrtv_tv_channel_options)
    val pressSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val info = LocalTvCardInfo.current
    val programmes = remember(info.key, channel.id) { info.nowNext(channel.id) }
    val nowTitle = programmes?.current?.title
    val offline = remember(info.badUrls, channel.id) {
        channel.streams.isNotEmpty() && channel.streams.all { it.url in info.badUrls }
    }
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .tvPressScale(pressSource, reduceAnimations)
                .semantics {
                    if (playing) stateDescription = playingLabel
                    else if (offline) stateDescription = offlineLabel
                }
                .combinedClickable(
                    interactionSource = pressSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    onClickLabel = channel.name,
                    onLongClickLabel = optionsLabel,
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = { menu = true },
                ),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .then(
                        if (playing) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                        else Modifier
                    ),
            ) {
                TvLogo(channel, Modifier.fillMaxSize(), corner = 0.dp, plate = true)
                val current = programmes?.current
                if (current != null && current.stop > current.start) {
                    val done = ((System.currentTimeMillis() - current.start).toFloat() /
                        (current.stop - current.start)).coerceIn(0f, 1f)
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
                    ) {
                        Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    channel.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (favorite) {
                    Text("★", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            val quality = channel.streams.firstOrNull()?.quality.orEmpty()
            if (quality.isNotBlank() || channel.isExtra || offline) {
                Text(
                    listOfNotNull(
                        quality.takeIf { it.isNotBlank() },
                        if (channel.isExtra) stringResource(I18nR.string.au13_tvextra_marker) else null,
                        if (offline) offlineLabel else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (nowTitle != null) {
                Text(
                    nowTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        TelosDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = {
                    Text(stringResource(if (favorite) I18nR.string.au12_tvui_favorite_remove else I18nR.string.au12_tvui_favorite_add))
                },
                onClick = { menu = false; actions.onFavorite(!favorite) },
            )
            actions.onMoveBefore?.let {
                DropdownMenuItem(text = { Text(stringResource(I18nR.string.au12_tvui_move_up)) }, onClick = { menu = false; it() })
            }
            actions.onMoveAfter?.let {
                DropdownMenuItem(text = { Text(stringResource(I18nR.string.au12_tvui_move_down)) }, onClick = { menu = false; it() })
            }
            DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_share)) }, onClick = { menu = false; actions.onShare() })
            actions.onEdit?.let {
                DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_edit)) }, onClick = { menu = false; it() })
            }
            actions.onDelete?.let {
                DropdownMenuItem(
                    text = { Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; it() },
                )
            }
        }
    }
}

/** True when the sampled opaque pixels are mostly light; null keeps the logo URL heuristic. */
internal fun logoArtworkIsLight(bitmap: Bitmap): Boolean? {
    if (bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE) return null
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    // Bound the work on the UI thread, regardless of the decoded artwork's actual dimensions.
    val columns = w.coerceAtMost(64)
    val rows = h.coerceAtMost(64)
    var opaque = 0
    var light = 0
    try {
        for (row in 0 until rows) {
            val y = ((2L * row + 1) * h / (2L * rows)).toInt()
            for (column in 0 until columns) {
                val x = ((2L * column + 1) * w / (2L * columns)).toInt()
                val px = bitmap.getPixel(x, y)
                if ((px ushr 24) > 128) {
                    opaque++
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    if (0.299f * r + 0.587f * g + 0.114f * b > 180f) light++
                }
            }
        }
    } catch (_: IllegalStateException) {
        return null
    }
    return if (opaque == 0) null else light.toFloat() / opaque > 0.6f
}
