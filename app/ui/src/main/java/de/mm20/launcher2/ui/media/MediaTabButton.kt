package de.mm20.launcher2.ui.media

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechCard

@Composable
internal fun MediaTabButton(
    index: Int,
    @DrawableRes iconRes: Int,
    @StringRes labelRes: Int,
    selected: Boolean,
    selectedBorderWidth: Dp,
    horizontalPadding: Dp,
    verticalPadding: Dp,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    onClick: () -> Unit,
) {
    val accent = TelosCyber.accentFor(index)
    val colors = MaterialTheme.colorScheme
    val borderColor = if (selected) accent else colors.onSurface.copy(alpha = 0.12f)
    val containerColor = if (selected) accent.copy(alpha = 0.18f) else colors.surfaceContainerLow.copy(alpha = 0.6f)
    val iconColor = if (selected) accent else colors.onSurfaceVariant
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .telosTechCard(
                borderColor = borderColor,
                shape = shape,
                borderWidth = if (selected) selectedBorderWidth else 1.dp,
                alpha = if (selected) 0.9f else 0.4f,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        contentAlignment = Alignment.Center,
    ) {
        if (showLabel) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                MediaTabIcon(iconRes, labelRes, iconColor, 20.dp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            MediaTabIcon(iconRes, labelRes, iconColor, 24.dp)
        }
    }
}

@Composable
private fun MediaTabIcon(
    @DrawableRes iconRes: Int,
    @StringRes labelRes: Int,
    tint: Color,
    size: Dp,
) {
    Icon(
        painter = painterResource(iconRes),
        contentDescription = stringResource(labelRes),
        modifier = Modifier.size(size),
        tint = tint,
    )
}
