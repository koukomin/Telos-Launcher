package de.mm20.launcher2.ui.system

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.freeze.AppControlAction
import de.mm20.launcher2.freeze.AppControlActionKind
import de.mm20.launcher2.freeze.AppHardeningPreset
import de.mm20.launcher2.freeze.AppHardeningPresets
import de.mm20.launcher2.freeze.AppStandbyBucket
import de.mm20.launcher2.freeze.CustomHardeningPreset
import de.mm20.launcher2.freeze.InstallerProvenance
import de.mm20.launcher2.freeze.UadSafetyTier
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.UiSpacing

/** Color-coded UAD-NG safety tier badge for debloat guardrails. */
@Composable
internal fun UadSafetyBadge(
    tier: UadSafetyTier,
    modifier: Modifier = Modifier,
) {
    if (tier == UadSafetyTier.Unknown) return
    val (labelRes, accent) = when (tier) {
        UadSafetyTier.Recommended -> I18nR.string.apps_status_uad_safe to TelosCyber.NeonGreen
        UadSafetyTier.Advanced -> I18nR.string.apps_status_uad_advanced to TelosCyber.NeonOrange
        UadSafetyTier.Expert -> I18nR.string.apps_status_uad_expert to TelosCyber.NeonMagenta
        UadSafetyTier.Unsafe -> I18nR.string.apps_status_uad_unsafe to MaterialTheme.colorScheme.error
        UadSafetyTier.Unknown -> return
    }
    StatusTagChip(
        text = stringResource(labelRes),
        accent = accent,
        modifier = modifier,
    )
}

/** Compact high-contrast status badge used in app rows and details headers. */
@Composable
internal fun StatusTagChip(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
) {
    val bg = accent.copy(alpha = 0.16f)
    val fg = readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerLow, accent)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = fg,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun standbyBucketLabel(bucket: AppStandbyBucket): String = stringResource(
    when (bucket) {
        AppStandbyBucket.Active -> I18nR.string.apps_bucket_active
        AppStandbyBucket.WorkingSet -> I18nR.string.apps_bucket_working
        AppStandbyBucket.Frequent -> I18nR.string.apps_bucket_frequent
        AppStandbyBucket.Rare -> I18nR.string.apps_bucket_rare
        AppStandbyBucket.Restricted -> I18nR.string.apps_bucket_restricted
    }
)

@Composable
internal fun provenanceLabel(provenance: InstallerProvenance): String = stringResource(
    when (provenance) {
        InstallerProvenance.PlayStore -> I18nR.string.apps_source_play
        InstallerProvenance.FDroid -> I18nR.string.apps_source_fdroid
        InstallerProvenance.TelosStore -> I18nR.string.apps_source_telos
        InstallerProvenance.AuroraStore -> I18nR.string.apps_source_aurora
        InstallerProvenance.Obtainium -> I18nR.string.apps_source_obtainium
        InstallerProvenance.System -> I18nR.string.apps_source_system
        InstallerProvenance.Sideloaded -> I18nR.string.apps_source_sideloaded
    }
)

@Composable
internal fun presetTitle(preset: AppHardeningPreset): String = stringResource(
    when (preset) {
        AppHardeningPreset.DeepSleep -> I18nR.string.apps_preset_deep_sleep
        AppHardeningPreset.OfflineOnly -> I18nR.string.apps_preset_offline
        AppHardeningPreset.PrivacyShield -> I18nR.string.apps_preset_privacy
        AppHardeningPreset.ResetDefault -> I18nR.string.apps_preset_reset
    }
)

@Composable
internal fun presetSummary(preset: AppHardeningPreset): String = stringResource(
    when (preset) {
        AppHardeningPreset.DeepSleep -> I18nR.string.apps_preset_deep_sleep_summary
        AppHardeningPreset.OfflineOnly -> I18nR.string.apps_preset_offline_summary
        AppHardeningPreset.PrivacyShield -> I18nR.string.apps_preset_privacy_summary
        AppHardeningPreset.ResetDefault -> I18nR.string.apps_preset_reset_summary
    }
)

internal fun presetIcon(preset: AppHardeningPreset): Int = when (preset) {
    AppHardeningPreset.DeepSleep -> BaseR.drawable.ac_unit_24px
    AppHardeningPreset.OfflineOnly -> BaseR.drawable.wifi_off_24px
    AppHardeningPreset.PrivacyShield -> BaseR.drawable.lock_24px
    AppHardeningPreset.ResetDefault -> BaseR.drawable.restart_alt_24px
}

internal fun presetAccent(preset: AppHardeningPreset): Color = when (preset) {
    AppHardeningPreset.DeepSleep -> TelosCyber.NeonCyan
    AppHardeningPreset.OfflineOnly -> TelosCyber.NeonMagenta
    AppHardeningPreset.PrivacyShield -> TelosCyber.NeonOrange
    AppHardeningPreset.ResetDefault -> TelosCyber.NeonGreen
}

/** Bottom sheet presenting the 4 built-in presets plus user-defined custom presets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppHardeningPresetSheet(
    targetCount: Int,
    onSelect: (AppHardeningPreset) -> Unit,
    onDismiss: () -> Unit,
    customPresets: List<CustomHardeningPreset> = emptyList(),
    onSelectCustom: ((CustomHardeningPreset) -> Unit)? = null,
    onCreateCustom: (() -> Unit)? = null,
    onDeleteCustom: ((String) -> Unit)? = null,
) {
    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TelosCyberHeading {
                Text(
                    text = if (targetCount > 1) {
                        "${stringResource(I18nR.string.apps_preset_title)} · ${stringResource(I18nR.string.apps_batch_selected, targetCount)}"
                    } else {
                        stringResource(I18nR.string.apps_preset_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            AppHardeningPreset.entries.forEach { preset ->
                val accent = presetAccent(preset)
                val shape = RoundedCornerShape(20.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .telosTechCard(
                            borderColor = accent,
                            shape = shape,
                            alpha = 0.45f,
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        )
                        .clickable { onSelect(preset) },
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sizeIn(minHeight = UiSpacing.TouchTarget)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            painter = painterResource(presetIcon(preset)),
                            contentDescription = null,
                            tint = readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerLow, accent),
                            modifier = Modifier.size(24.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = presetTitle(preset),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = presetSummary(preset),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (customPresets.isNotEmpty() && onSelectCustom != null) {
                Text(
                    text = stringResource(I18nR.string.apps_custom_presets_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                customPresets.forEach { custom ->
                    val shape = RoundedCornerShape(20.dp)
                    val summaryParts = buildList {
                        if (custom.freeze) add(stringResource(I18nR.string.apps_batch_freeze))
                        custom.standbyBucket?.let { add(it) }
                        if (custom.blockWifi || custom.blockMobile || custom.blockBackground) {
                            add(stringResource(I18nR.string.net_hub_cat_firewall))
                        }
                        if (custom.deniedAppOps.isNotEmpty()) {
                            add("${custom.deniedAppOps.size} AppOps")
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .telosTechCard(
                                borderColor = TelosCyber.NeonGreen,
                                shape = shape,
                                alpha = 0.4f,
                                backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            )
                            .clickable { onSelectCustom(custom) },
                        shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = UiSpacing.TouchTarget)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(BaseR.drawable.tune_24px),
                                contentDescription = null,
                                tint = readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerLow, TelosCyber.NeonGreen),
                                modifier = Modifier.size(22.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = custom.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (summaryParts.isNotEmpty()) {
                                    Text(
                                        text = summaryParts.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (onDeleteCustom != null) {
                                IconButton(onClick = { onDeleteCustom(custom.id) }) {
                                    Icon(
                                        painter = painterResource(BaseR.drawable.delete_24px),
                                        contentDescription = stringResource(I18nR.string.hc_remove),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (onCreateCustom != null) {
                OutlinedButton(
                    onClick = onCreateCustom,
                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = UiSpacing.TouchTarget),
                ) {
                    Text(stringResource(I18nR.string.apps_custom_preset_create))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Sheet to create a user-defined hardening preset combining Freeze, Standby Bucket, Firewall & AppOps. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CustomPresetEditorSheet(
    onSave: (CustomHardeningPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var freeze by remember { mutableStateOf(false) }
    var bucket by remember { mutableStateOf<AppStandbyBucket?>(null) }
    var blockWifi by remember { mutableStateOf(false) }
    var blockMobile by remember { mutableStateOf(false) }
    var blockBackground by remember { mutableStateOf(true) }
    var blockScreenOff by remember { mutableStateOf(false) }
    var deniedOps by remember { mutableStateOf(setOf("RUN_IN_BACKGROUND", "READ_CLIPBOARD")) }

    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TelosCyberHeading {
                Text(
                    text = stringResource(I18nR.string.apps_custom_preset_create),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(I18nR.string.apps_custom_preset_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = UiSpacing.TouchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(I18nR.string.apps_batch_freeze), modifier = Modifier.weight(1f))
                Switch(checked = freeze, onCheckedChange = { freeze = it })
            }
            Text(
                text = stringResource(I18nR.string.apps_bucket_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppStandbyBucket.entries.forEach { candidate ->
                    FilterChip(
                        selected = bucket == candidate,
                        onClick = { bucket = if (bucket == candidate) null else candidate },
                        label = { Text(standbyBucketLabel(candidate)) },
                    )
                }
            }
            Text(
                text = stringResource(I18nR.string.apps_control_firewall_inline),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = blockWifi, onClick = { blockWifi = !blockWifi }, label = { Text(stringResource(I18nR.string.netfw_t_wifi)) })
                FilterChip(selected = blockMobile, onClick = { blockMobile = !blockMobile }, label = { Text(stringResource(I18nR.string.netfw_t_mobile)) })
                FilterChip(selected = blockBackground, onClick = { blockBackground = !blockBackground }, label = { Text(stringResource(I18nR.string.netfw_t_background)) })
                FilterChip(selected = blockScreenOff, onClick = { blockScreenOff = !blockScreenOff }, label = { Text(stringResource(I18nR.string.netfw_t_screen_off)) })
            }
            Text(
                text = stringResource(I18nR.string.apps_control_appops_inline),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppHardeningPresets.KEY_APP_OPS.forEach { op ->
                    val selected = op in deniedOps
                    FilterChip(
                        selected = selected,
                        onClick = { deniedOps = if (selected) deniedOps - op else deniedOps + op },
                        label = { Text(op.lowercase().replace('_', ' ')) },
                    )
                }
            }
            Button(
                onClick = {
                    onSave(
                        CustomHardeningPreset(
                            name = name.trim().ifBlank { "Custom Preset" },
                            freeze = freeze,
                            standbyBucket = bucket?.cliName,
                            blockWifi = blockWifi,
                            blockMobile = blockMobile,
                            blockBackground = blockBackground,
                            blockScreenOff = blockScreenOff,
                            deniedAppOps = deniedOps.toList(),
                        )
                    )
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = UiSpacing.TouchTarget),
            ) {
                Text(stringResource(I18nR.string.hc_save))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Compact sheet for choosing an Android App Standby Bucket in batch operations. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StandbyBucketPickerSheet(
    targetCount: Int,
    onSelect: (AppStandbyBucket) -> Unit,
    onDismiss: () -> Unit,
) {
    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TelosCyberHeading {
                Text(
                    text = "${stringResource(I18nR.string.apps_bucket_title)} · ${stringResource(I18nR.string.apps_batch_selected, targetCount)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            AppStandbyBucket.entries.forEach { bucket ->
                val shape = RoundedCornerShape(16.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(bucket) },
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sizeIn(minHeight = UiSpacing.TouchTarget)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = standbyBucketLabel(bucket),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = bucket.cliName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Bottom sheet showing recent Freeze / Firewall / AppOps / Preset / Bucket / Component / ART actions with 1-tap Undo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppControlHistorySheet(
    entries: List<AppControlAction>,
    busyId: String?,
    onUndo: (AppControlAction) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TelosCyberHeading(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(I18nR.string.apps_history_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (entries.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(I18nR.string.apps_history_clear))
                    }
                }
            }
            if (entries.isEmpty()) {
                Text(
                    text = stringResource(I18nR.string.apps_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.id }) { action ->
                        val rel = DateUtils.getRelativeTimeSpanString(
                            action.timestampMs,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS,
                        ).toString()
                        val kindLabel = when (action.kind) {
                            AppControlActionKind.Freeze -> stringResource(I18nR.string.apps_batch_freeze)
                            AppControlActionKind.Unfreeze -> stringResource(I18nR.string.apps_batch_unfreeze)
                            AppControlActionKind.FirewallRule -> stringResource(I18nR.string.netfw_title)
                            AppControlActionKind.AppOp -> stringResource(I18nR.string.telos_apps_tab_appops)
                            AppControlActionKind.Preset -> stringResource(I18nR.string.apps_preset_title)
                            AppControlActionKind.ArtOptimize -> stringResource(I18nR.string.art_optimizer_title)
                            AppControlActionKind.StandbyBucket -> stringResource(I18nR.string.apps_bucket_title)
                            AppControlActionKind.ComponentToggle -> stringResource(I18nR.string.store_component_blocker)
                        }
                        val accent = when (action.kind) {
                            AppControlActionKind.Freeze -> TelosCyber.NeonCyan
                            AppControlActionKind.Unfreeze -> TelosCyber.NeonGreen
                            AppControlActionKind.FirewallRule -> TelosCyber.NeonMagenta
                            AppControlActionKind.AppOp -> TelosCyber.NeonOrange
                            AppControlActionKind.Preset -> TelosCyber.NeonCyan
                            AppControlActionKind.ArtOptimize -> TelosCyber.NeonGreen
                            AppControlActionKind.StandbyBucket -> TelosCyber.NeonCyan
                            AppControlActionKind.ComponentToggle -> TelosCyber.NeonOrange
                        }
                        val shape = RoundedCornerShape(16.dp)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .telosTechCard(
                                    borderColor = accent,
                                    shape = shape,
                                    alpha = 0.3f,
                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = action.appLabel.ifBlank { action.packageName },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val detailLine = buildString {
                                        append(kindLabel)
                                        if (action.detail.isNotBlank()) {
                                            append(" · ")
                                            append(action.detail)
                                        }
                                        append(" · ")
                                        append(rel)
                                    }
                                    Text(
                                        text = detailLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (action.canUndo) {
                                    FilledTonalButton(
                                        onClick = { onUndo(action) },
                                        enabled = busyId == null,
                                        modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                                    ) {
                                        Text(stringResource(I18nR.string.apps_history_undo))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
