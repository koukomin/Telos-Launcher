package de.mm20.launcher2.ui.system

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.freeze.UadSafetyTier
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.store.AppIcon

/** One scrolling container keeps controls reachable in short windows and at large font scales. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FreezeDeskGrid(
    apps: List<InstalledSystemRow>,
    listView: Boolean,
    onSelect: (InstalledSystemRow) -> Unit,
    header: @Composable () -> Unit,
    icon: @Composable (InstalledSystemRow) -> Unit = { AppIcon(it.pkg, it.label, 72) },
    selectedKeys: Set<String> = emptySet(),
    onToggleSelection: ((InstalledSystemRow) -> Unit)? = null,
    onQuickFreeze: ((InstalledSystemRow) -> Unit)? = null,
    busyPkg: String? = null,
    highlightedRowKey: String? = null,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val fontScale = LocalDensity.current.fontScale
    val haptics = LocalHapticFeedback.current
    val inMultiSelect = selectedKeys.isNotEmpty()
    LazyVerticalGrid(
        state = gridState,
        columns =
            if (listView) GridCells.Fixed(1)
            else GridCells.Adaptive(100.dp * fontScale.coerceAtLeast(1f)),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (inMultiSelect) 128.dp else 96.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "controls", span = { GridItemSpan(maxLineSpan) }) { header() }
        items(apps, key = { it.rowKey }) { app ->
            val isMultiSelected = app.rowKey in selectedKeys
            val isHighlighted = highlightedRowKey != null && highlightedRowKey == app.rowKey
            val status =
                stringResource(
                    if (app.frozen) I18nR.string.hf_freeze_frozen
                    else if (app.running) I18nR.string.freeze_dashboard_running_now
                    else if (app.system) I18nR.string.netfw_filter_system
                    else I18nR.string.netfw_filter_user
                )
            val shape = MaterialTheme.shapes.large
            val borderColor = when {
                isMultiSelected -> telosAccentFor(1)
                isHighlighted -> telosAccentFor(0)
                app.firewallBlocked -> MaterialTheme.colorScheme.error
                app.frozen -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.primary
            }
            val borderAlpha = when {
                isMultiSelected -> 0.9f
                isHighlighted -> 0.8f
                app.frozen || app.firewallBlocked -> 0.55f
                else -> 0.15f
            }
            val containerBg = when {
                isMultiSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                isHighlighted -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
            Surface(
                modifier =
                    Modifier.fillMaxWidth()
                        .telosTechCard(
                            borderColor = borderColor,
                            shape = shape,
                            alpha = borderAlpha,
                            backgroundColor = containerBg,
                        )
                        .clip(shape)
                        .combinedClickable(
                            onClick = {
                                if (inMultiSelect && onToggleSelection != null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleSelection(app)
                                } else {
                                    onSelect(app)
                                }
                            },
                            onLongClick = if (onToggleSelection != null) {
                                {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleSelection(app)
                                }
                            } else null,
                        )
                        .semantics { stateDescription = status },
                shape = shape,
                color = containerBg,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                if (listView) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FreezeDeskIcon(
                            app = app,
                            icon = icon,
                            isSelected = isMultiSelected,
                            size = 56.dp,
                            onIconClick = if (onToggleSelection != null) {
                                {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleSelection(app)
                                }
                            } else null,
                        )
                        Column(
                            Modifier.weight(1f).padding(start = 12.dp, end = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$status · ${app.size}",
                                style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (app.frozen || app.firewallBlocked || app.firewallLimited || app.dormant || app.blockedHits > 0 || app.uadTier != UadSafetyTier.Unknown) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (app.frozen) {
                                        StatusTagChip(
                                            text = stringResource(I18nR.string.hf_freeze_frozen),
                                            accent = telosAccentFor(0),
                                            iconRes = BaseR.drawable.ac_unit_24px,
                                        )
                                    }
                                    if (app.dormant && !app.frozen) {
                                        StatusTagChip(
                                            text = stringResource(I18nR.string.apps_status_dormant),
                                            accent = telosAccentFor(3),
                                            iconRes = BaseR.drawable.schedule_24px,
                                        )
                                    }
                                    if (app.firewallBlocked) {
                                        StatusTagChip(
                                            text = stringResource(I18nR.string.apps_status_net_blocked),
                                            accent = telosAccentFor(2),
                                            iconRes = BaseR.drawable.wifi_off_24px,
                                        )
                                    } else if (app.firewallLimited) {
                                        StatusTagChip(
                                            text = stringResource(I18nR.string.apps_status_net_partial),
                                            accent = telosAccentFor(3),
                                            iconRes = BaseR.drawable.rule_settings_24px,
                                        )
                                    }
                                    if (app.blockedHits > 0) {
                                        StatusTagChip(
                                            text = stringResource(I18nR.string.apps_firewall_blocked_hits, app.blockedHits),
                                            accent = telosAccentFor(2),
                                        )
                                    }
                                    UadSafetyBadge(app.uadTier)
                                }
                            }
                        }
                        if (!inMultiSelect && onQuickFreeze != null) {
                            val isBusy = busyPkg == app.pkg
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onQuickFreeze(app)
                                },
                                enabled = busyPkg == null,
                                modifier = Modifier.sizeIn(minWidth = UiSpacing.TouchTarget, minHeight = UiSpacing.TouchTarget),
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        painter = painterResource(
                                            if (app.frozen) BaseR.drawable.play_arrow_24px else BaseR.drawable.ac_unit_24px
                                        ),
                                        contentDescription = stringResource(
                                            if (app.frozen) I18nR.string.freeze_hub_unfreeze else I18nR.string.freeze_widget_freeze_now
                                        ),
                                        tint = if (app.frozen) {
                                            readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerLow, telosAccentFor(1))
                                        } else {
                                            readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerLow, telosAccentFor(0))
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.padding(horizontal = 10.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FreezeDeskIcon(
                            app = app,
                            icon = icon,
                            isSelected = isMultiSelected,
                            size = 72.dp,
                            onIconClick = if (onToggleSelection != null) {
                                {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleSelection(app)
                                }
                            } else null,
                        )
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FreezeDeskIcon(
    app: InstalledSystemRow,
    icon: @Composable (InstalledSystemRow) -> Unit,
    isSelected: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onIconClick: (() -> Unit)?,
) {
    val boxModifier = Modifier
        .size(size)
        .let { m -> if (onIconClick != null) m.clickable(onClick = onIconClick) else m }
    Box(boxModifier, contentAlignment = Alignment.Center) {
        icon(app)
        if (isSelected) {
            Surface(
                modifier = Modifier.align(Alignment.TopStart),
                shape = CircleShape,
                color = telosAccentFor(1),
                contentColor = androidx.compose.ui.graphics.Color.Black,
            ) {
                Icon(
                    painterResource(BaseR.drawable.check_24px),
                    contentDescription = null,
                    modifier = Modifier.padding(3.dp).size(16.dp),
                )
            }
        } else if (app.running) {
            Box(
                Modifier.align(Alignment.TopStart)
                    .size(12.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
        if (app.frozen) {
            Surface(
                modifier = Modifier.align(Alignment.TopEnd),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    painterResource(BaseR.drawable.ac_unit_24px),
                    contentDescription = null,
                    modifier = Modifier.padding(3.dp).size(16.dp),
                )
            }
        }
        if (app.firewallBlocked || app.firewallLimited) {
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd),
                shape = CircleShape,
                color = if (app.firewallBlocked) MaterialTheme.colorScheme.error else telosAccentFor(3),
                contentColor = if (app.firewallBlocked) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
            ) {
                Icon(
                    painterResource(if (app.firewallBlocked) BaseR.drawable.wifi_off_24px else BaseR.drawable.rule_settings_24px),
                    contentDescription = null,
                    modifier = Modifier.padding(2.dp).size(14.dp),
                )
            }
        }
    }
}
