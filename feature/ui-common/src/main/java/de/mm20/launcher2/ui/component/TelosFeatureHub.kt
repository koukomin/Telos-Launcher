package de.mm20.launcher2.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.layout.UiRadius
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
    // Null = style default accent (legacy cyan in the legacy style, theme primary otherwise).
    accent: Color? = null,
    checked: Boolean? = null,
    checkedEnabled: Boolean = true,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val resolvedAccent = accent ?: telosAccentFor(0)
    val isToggle = checked != null && onCheckedChange != null
    val contentAlpha = if (isToggle && !checkedEnabled) 0.38f else 1f
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stackSwitch = isToggle && AdaptiveLayoutPolicy.stackPreference(
            maxWidth.value,
            LocalDensity.current.fontScale,
        )
        val interactionModifier = if (isToggle) {
            Modifier.toggleable(
                value = checked,
                enabled = checkedEnabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
        } else {
            Modifier.clickable(onClick = onClick)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .telosTechCard(
                    borderColor = resolvedAccent.copy(alpha = if (isToggle && !checkedEnabled) 0.35f else 0.85f),
                    shape = RoundedCornerShape(UiRadius.Large),
                    backgroundColor = scheme.surfaceContainerLow,
                )
                .then(interactionModifier)
                .heightIn(min = UiSpacing.TouchTarget)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (icon != null) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(UiRadius.Medium))
                            .background(resolvedAccent.copy(alpha = 0.22f))
                            .alpha(contentAlpha),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            tint = readableTechTextColor(
                                resolvedAccent.copy(alpha = 0.22f).compositeOver(scheme.surfaceContainerLow),
                                resolvedAccent,
                                scheme.primary,
                            ),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f).alpha(contentAlpha)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    if (!summary.isNullOrBlank()) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (isToggle && !stackSwitch) {
                    Switch(
                        checked = checked,
                        onCheckedChange = null,
                        enabled = checkedEnabled,
                    )
                }
            }
            if (isToggle && stackSwitch) {
                Box(
                    Modifier
                        .align(Alignment.End)
                        .padding(top = 8.dp),
                ) {
                    Switch(
                        checked = checked,
                        onCheckedChange = null,
                        enabled = checkedEnabled,
                    )
                }
            }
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
    // Null = style default; TelosCyberSectionLabel resolves it (index-0 accent).
    accent: Color? = null,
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

@OptIn(ExperimentalLayoutApi::class)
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
    val borderAccent = telosAccentFor(0)
    val ramAccent = telosAccentFor(1)
    val batteryAccent = telosAccentFor(3)
    Column(
        modifier
            .fillMaxWidth()
            .telosTechCard(
                borderColor = borderAccent,
                shape = RoundedCornerShape(UiRadius.Large),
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
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ramLine?.let { HeroChip(it, ramAccent) }
            storageLine?.let { HeroChip(it, borderAccent) }
            batteryLine?.let { HeroChip(it, batteryAccent) }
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
    )
}
