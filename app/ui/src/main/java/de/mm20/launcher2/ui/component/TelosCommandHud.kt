package de.mm20.launcher2.ui.component

import androidx.compose.material3.ExperimentalMaterial3Api

import de.mm20.launcher2.base.R as BaseR
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.ui.layout.UiSpacing

/**
 * Compact Cyber-Tech command strip: search stays an icon until opened, filters and
 * bulk actions are 48dp icons with long-press labels, optional HUD status line.
 */
data class TelosHudAction(
    val id: String,
    val icon: Int,
    val label: String,
    val selected: Boolean = false,
    val badge: String? = null,
    val accent: Color = TelosCyber.NeonCyan,
    val onClick: () -> Unit,
)

@Composable
fun TelosCommandHud(
    actions: List<TelosHudAction>,
    modifier: Modifier = Modifier,
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    searchPlaceholder: String = "",
    status: String? = null,
    fitWidth: Boolean = false,
    pinnedActionsKey: String? = null,
) {
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { context.getSharedPreferences("telos_hud_pins", android.content.Context.MODE_PRIVATE) }
    var pinnedIds by remember(preferences, pinnedActionsKey) {
        mutableStateOf(pinnedActionsKey?.let { preferences.getStringSet(it, emptySet())?.toSet() }.orEmpty())
    }
    DisposableEffect(preferences, pinnedActionsKey) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == pinnedActionsKey) pinnedIds = preferences.getStringSet(key, emptySet())?.toSet().orEmpty()
        }
        if (pinnedActionsKey != null) preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val orderedActions = remember(actions, pinnedIds) { actions.sortedByDescending { it.id in pinnedIds } }
    var searchOpen by rememberSaveable { mutableStateOf(!searchQuery.isNullOrBlank()) }
    var helpOpen by androidx.compose.runtime.remember { mutableStateOf(false) }
    val searching = searchOpen || !searchQuery.isNullOrBlank()
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        if (onSearchQueryChange != null && searchQuery != null) {
            AnimatedVisibility(
                visible = searching,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                TelosSearchBar(searchQuery, onSearchQueryChange, searchPlaceholder)
            }
        }
        val colors = MaterialTheme.colorScheme
        val plate = TelosSurfaceTokens.cardOpaque()
        val canSearch = onSearchQueryChange != null && searchQuery != null
        val count = actions.size + if (canSearch) 1 else 0
        val gap = 4.dp
        val scroll = rememberScrollState()
        Row(
            Modifier.fillMaxWidth().telosTechCard(
                shape = MaterialTheme.shapes.large,
                alpha = 0.7f,
                backgroundColor = plate,
            ).padding(horizontal = UiSpacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (count > 0) {
                TelosHudIcon(
                    selected = false,
                    onClick = { helpOpen = true },
                    icon = BaseR.drawable.help_24px,
                    label = stringResource(I18nR.string.help),
                )
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                // Fill evenly only when each action has its full target and badges have room.
                val distribute = fitWidth && maxWidth >= UiSpacing.TouchTarget * count +
                    gap * (count - 1).coerceAtLeast(0) + UiSpacing.Small * actions.count { !it.badge.isNullOrBlank() }
                Row(
                    Modifier.fillMaxWidth().then(if (distribute) Modifier else Modifier.horizontalScroll(scroll)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (distribute) Arrangement.SpaceEvenly else Arrangement.spacedBy(gap),
                ) {
                    if (onSearchQueryChange != null && searchQuery != null) {
                        Box(contentAlignment = Alignment.Center) {
                            TelosHudIcon(
                                selected = searching,
                                onClick = {
                                    searchOpen = !searching
                                    if (searching) onSearchQueryChange("")
                                },
                                icon = BaseR.drawable.search_24px,
                                label = searchPlaceholder,
                            )
                        }
                    }
                    orderedActions.forEach { action ->
                        val button = @Composable {
                            TelosHudIcon(
                                selected = action.selected,
                                onClick = action.onClick,
                                icon = action.icon,
                                label = action.label,
                                accent = action.accent,
                            )
                        }
                        val badge = action.badge
                        Box(contentAlignment = Alignment.Center) {
                            if (badge.isNullOrBlank()) button()
                            else BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = action.accent,
                                        contentColor = readableTechTextColor(action.accent, colors.onPrimary),
                                    ) {
                                        Text(badge, style = MaterialTheme.typography.labelSmall)
                                    }
                                },
                                modifier = Modifier.padding(end = UiSpacing.Small),
                            ) { button() }
                        }
                    }
                }
            }
        }
        if (!status.isNullOrBlank()) {
            TelosDotMatrixText(
                text = status,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .background(plate, MaterialTheme.shapes.small)
                    .padding(horizontal = UiSpacing.Small, vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                fontSize = 11.sp,
                color = readableTechTextColor(plate, colors.onSurfaceVariant, colors.onSurface),
            )
        }
    }
    if (helpOpen) {
        AlertDialog(
            onDismissRequest = { helpOpen = false },
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.help)) } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (onSearchQueryChange != null && searchQuery != null) {
                        TextButton(onClick = {
                            helpOpen = false
                            searchOpen = !searching
                            if (searching) onSearchQueryChange("")
                        }) {
                            Icon(painterResource(BaseR.drawable.search_24px), contentDescription = null)
                            Text(searchPlaceholder, Modifier.padding(start = UiSpacing.Small))
                        }
                    }
                    actions.forEach { action ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    helpOpen = false
                                    action.onClick()
                                },
                                modifier = Modifier.weight(1f).semantics { selected = action.selected },
                            ) {
                                Icon(painterResource(action.icon), contentDescription = null)
                                Text(action.label, Modifier.padding(start = UiSpacing.Small))
                            }
                            if (pinnedActionsKey != null) {
                                val pinned = action.id in pinnedIds
                                val pinLabel = stringResource(if (pinned) I18nR.string.menu_favorites_unpin else I18nR.string.notes_pin)
                                IconButton(onClick = {
                                    pinnedIds = if (pinned) pinnedIds - action.id else pinnedIds + action.id
                                    preferences.edit().putStringSet(pinnedActionsKey, pinnedIds).apply()
                                }) {
                                    Icon(
                                        painterResource(if (pinned) BaseR.drawable.star_24px_filled else BaseR.drawable.star_24px_outlined),
                                        contentDescription = "$pinLabel: ${action.label}",
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { helpOpen = false }) {
                    Text(stringResource(I18nR.string.hc_close))
                }
            },
        )
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelosHudIcon(
    selected: Boolean,
    onClick: () -> Unit,
    icon: Int,
    label: String,
    accent: Color = TelosCyber.NeonCyan,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (selected) colors.secondaryContainer else TelosSurfaceTokens.cardOpaque()
    val foreground = if (selected) {
        readableTechTextColor(container, accent, colors.onSecondaryContainer)
    } else {
        readableTechTextColor(container, colors.onSurfaceVariant, colors.onSurface)
    }
    Tooltip(tooltipText = label) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(UiSpacing.TouchTarget)
                .background(container, CircleShape)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                },
        ) {
            TelosCyberIcon(
                painter = painterResource(icon),
                contentDescription = null,
                isSelected = selected,
                accentColor = accent,
                iconSize = 22.dp,
                foregroundColor = foreground,
            )
        }
    }
}
