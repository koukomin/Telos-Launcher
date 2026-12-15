package de.mm20.launcher2.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.layout.UiSpacing

/**
 * Essentials-inspired feature row: pastel icon well, title, summary, optional switch.
 * Surfaces stay Cyber-Tech ([telosTechCard]) and opaque over wallpaper glass.
 */
@Composable
fun TelosFeatureCard(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: Int? = null,
    accent: Color = TelosCyber.NeonCyan,
    checked: Boolean? = null,
    checkedEnabled: Boolean = true,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .telosTechCard(
                borderColor = accent.copy(alpha = 0.85f),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = scheme.surfaceContainerLow,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (checked != null && onCheckedChange != null) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = checkedEnabled,
            )
        }
    }
}

data class TelosHubFeature(
    val id: String,
    val title: String,
    val summary: String,
    val keywords: String,
    val icon: Int,
    val accent: Color,
    val onOpen: () -> Unit,
)

@Composable
fun TelosFeatureSection(
    title: String,
    features: List<TelosHubFeature>,
    query: String,
    accent: Color = TelosCyber.NeonCyan,
) {
    val q = query.trim()
    val visible = remember(features, q) {
        if (q.isEmpty()) features
        else {
            val needle = q.lowercase()
            features.filter {
                it.title.contains(needle, true) ||
                    it.summary.contains(needle, true) ||
                    it.keywords.contains(needle, true)
            }
        }
    }
    if (visible.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TelosCyberSectionLabel(title, accent = accent)
        visible.forEach { item ->
            TelosFeatureCard(
                title = item.title,
                summary = item.summary,
                icon = item.icon,
                accent = item.accent,
                onClick = item.onOpen,
            )
        }
    }
}

@Composable
fun TelosDeviceHero(
    modelLine: String,
    androidLine: String,
    uptime: String,
    ramLine: String?,
    storageLine: String?,
    batteryLine: String?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .telosTechCard(
                borderColor = TelosCyber.NeonCyan,
                shape = RoundedCornerShape(28.dp),
                backgroundColor = scheme.surfaceContainerLow,
            )
            .padding(UiSpacing.Content),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            modelLine,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
        )
        Text(androidLine, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Text(uptime, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.8f))
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            ramLine?.let { HeroChip(it, TelosCyber.NeonGreen) }
            storageLine?.let { HeroChip(it, TelosCyber.NeonCyan) }
            batteryLine?.let { HeroChip(it, TelosCyber.NeonOrange) }
        }
    }
}

@Composable
private fun HeroChip(text: String, accent: Color) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(accent.copy(alpha = 0.18f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
