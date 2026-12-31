package de.mm20.launcher2.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.theme.LocalOnWallpaper
import de.mm20.launcher2.ui.theme.rememberWallpaperContentStyle

/**
 * Shared Cyber-Tech accent palette for Telos virtual apps. Neon borders + opaque Material
 * containers (never transparent surface as icon/text). Surface role names live in
 * [TelosSurfaceTokens] (mirrors ui-kmp Helix kit).
 */
object TelosCyber {
    val NeonGreen = Color(0xFF00E676)
    val NeonCyan = Color(0xFF00F0FF)
    val NeonMagenta = Color(0xFFFF007F)
    val NeonOrange = Color(0xFFFF9100)

    fun accentFor(index: Int): Color =
        when (index.mod(4)) {
            0 -> NeonCyan
            1 -> NeonGreen
            2 -> NeonMagenta
            else -> NeonOrange
        }
}

/** Opaque tonal tech card: neon border over [TelosSurfaceTokens.cardOpaque] (glass-safe). */
@Composable
fun Modifier.telosTechSurface(
    borderColor: Color = TelosCyber.NeonCyan,
    shape: Shape = RoundedCornerShape(18.dp),
    borderWidth: Dp = 1.2.dp,
): Modifier =
    telosTechCard(
        borderColor = borderColor,
        shape = shape,
        borderWidth = borderWidth,
        alpha = 0.92f,
        backgroundColor = TelosSurfaceTokens.cardOpaque(),
    )

@Composable
fun TelosCyberAppBarTitle(
    title: String,
    status: String? = null,
    statusColor: Color = TelosCyber.NeonCyan,
    modifier: Modifier = Modifier,
    titleColor: Color? = null,
) {
    val wallpaper = if (titleColor == null && LocalOnWallpaper.current) rememberWallpaperContentStyle(backing = false) else null
    TelosCyberHeading(modifier.then(wallpaper?.modifier ?: Modifier)) {
        Column {
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = titleColor ?: wallpaper?.color ?: LocalContentColor.current,
            )
            if (!status.isNullOrBlank()) {
                val statusBackground = MaterialTheme.colorScheme.surfaceContainerHigh
                TelosDotMatrixText(
                    text = status.uppercase(),
                    maxLines = 1,
                    fontSize = 10.sp,
                    letterSpacing = 0.75.sp,
                    color = readableTechTextColor(
                        statusBackground,
                        statusColor,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .background(statusBackground, CircleShape)
                        .padding(horizontal = UiSpacing.Small),
                )
            }
        }
    }
}

/** A shared title rail; no extra root backing or fixed text height. */
@Composable
fun TelosCyberHeading(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(3.dp)
                .height(24.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(UiSpacing.Small))
        Box(Modifier.weight(1f, fill = false)) { content() }
    }
}

@Composable
fun TelosCyberSectionLabel(
    text: String,
    accent: Color = TelosCyber.NeonCyan,
    modifier: Modifier = Modifier,
) {
    val resolvedAccent = readableTechTextColor(
        TelosSurfaceTokens.cardOpaque(),
        accent,
        MaterialTheme.colorScheme.primary,
    )
    TelosDotMatrixText(
        text = text.uppercase(),
        modifier = modifier.padding(vertical = 4.dp),
        color = resolvedAccent,
        fontSize = 11.sp,
    )
}

@Composable
fun TelosCyberHubTile(
    title: String,
    value: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = TelosCyber.NeonCyan,
) {
    val shape = MaterialTheme.shapes.large
    val fill = TelosSurfaceTokens.cardOpaque()
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = shape,
        color = Color.Transparent,
        contentColor = readableTechTextColor(fill, colors.onSurface),
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 108.dp)
                .telosTechSurface(borderColor = accent, shape = shape),
    ) {
        Column(Modifier.padding(UiSpacing.Content)) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = readableTechTextColor(fill, accent, colors.primary),
            )
            Spacer(Modifier.height(UiSpacing.Gap))
            Text(
                title,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = readableTechTextColor(fill, colors.onSurfaceVariant, colors.onSurface),
            )
        }
    }
}

@Composable
fun TelosCyberStatChip(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = TelosCyber.NeonMagenta,
) {
    val colors = MaterialTheme.colorScheme
    val fill = TelosSurfaceTokens.cardOpaque()
    Column(
        modifier
            .telosTechSurface(borderColor = accent, shape = MaterialTheme.shapes.medium)
            .heightIn(min = UiSpacing.TouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small)
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = readableTechTextColor(fill, accent, colors.primary),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = readableTechTextColor(fill, colors.onSurfaceVariant, colors.onSurface),
        )
    }
}

@Composable
fun TelosCyberMetricRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = TelosCyber.NeonGreen,
) {
    val resolvedAccent = readableTechTextColor(
        TelosSurfaceTokens.cardOpaque(),
        accent,
        MaterialTheme.colorScheme.primary,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TelosDotMatrixText(label.uppercase(), fontSize = 10.sp, color = resolvedAccent)
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// INVARIANT: reserve title space before placing optional 48dp actions.
internal fun needsCompactActions(widthDp: Int, scale: Float, buttons: Int) =
    widthDp < buttons * 48 + 48 + 144 * scale.coerceAtLeast(1f)

@Composable
internal fun compactActionBar(buttons: Int): Boolean {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    return needsCompactActions((width / density.density).toInt(), density.fontScale, buttons)
}
