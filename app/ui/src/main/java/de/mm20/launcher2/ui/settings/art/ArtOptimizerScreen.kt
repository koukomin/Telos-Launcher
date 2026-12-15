package de.mm20.launcher2.ui.settings.art
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.appmanagement.art.AuditedAppEntry
import de.mm20.launcher2.appmanagement.art.OptimizationBucket
import de.mm20.launcher2.appmanagement.art.ProfileDiagnosticResult
import de.mm20.launcher2.appmanagement.art.TelosArtOptimizer
import de.mm20.launcher2.preferences.ArtBenchmarkRecord
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.CheckboxPreference
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data object ArtOptimizerRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ArtOptimizerScreen() {
    val context = LocalContext.current
    val viewModel: ArtOptimizerViewModel = viewModel()

    val masterEnabled by viewModel.masterEnabled.collectAsStateWithLifecycle(false)
    val selectedProfile by viewModel.profile.collectAsStateWithLifecycle(TelosArtOptimizer.PROFILE_SPEED_PROFILE)
    val fallbackEmptyProf by viewModel.fallbackEmptyProfileToSpeed.collectAsStateWithLifecycle(true)
    val storePostInstall by viewModel.storePostInstall.collectAsStateWithLifecycle(false)
    val skipFrozenApps by viewModel.skipFrozenApps.collectAsStateWithLifecycle(false)
    val frozenAppsMode by viewModel.frozenAppsMode.collectAsStateWithLifecycle(TelosArtOptimizer.FROZEN_MODE_SKIP)
    val sqliteEnabled by viewModel.sqliteOptimizeEnabled.collectAsStateWithLifecycle(false)

    val scheduled by viewModel.scheduled.collectAsStateWithLifecycle(false)
    val frequencyDays by viewModel.frequencyDays.collectAsStateWithLifecycle(1L)
    val requireCharging by viewModel.requireCharging.collectAsStateWithLifecycle(true)
    val requireIdle by viewModel.requireIdle.collectAsStateWithLifecycle(true)
    val requireBatteryNotLow by viewModel.requireBatteryNotLow.collectAsStateWithLifecycle(true)
    val skipPowerSave by viewModel.skipPowerSave.collectAsStateWithLifecycle(true)

    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val sqliteState by viewModel.sqliteState.collectAsStateWithLifecycle()
    val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
    val isScanningAudit by viewModel.isScanningAudit.collectAsStateWithLifecycle()
    val privilegedAvailable by viewModel.privilegedAvailable.collectAsStateWithLifecycle()
    val benchmarkRecords by viewModel.benchmarkRecords.collectAsStateWithLifecycle(emptyMap())

    val selectedApp by viewModel.selectedApp.collectAsStateWithLifecycle()
    val selectedAppDiag by viewModel.selectedAppDiagnostic.collectAsStateWithLifecycle()
    val isBenchmarking by viewModel.isBenchmarking.collectAsStateWithLifecycle()
    val benchmarkError by viewModel.benchmarkError.collectAsStateWithLifecycle()
    val isSingleAppBusy by viewModel.isSingleAppBusy.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilterName by rememberSaveable { mutableStateOf(ArtAppFilter.ALL.name) }
    val activeFilter = remember(activeFilterName) {
        ArtAppFilter.entries.firstOrNull { it.name == activeFilterName } ?: ArtAppFilter.ALL
    }
    var showOverflowMenu by remember { mutableStateOf(false) }

    LaunchedEffect(masterEnabled) {
        if (masterEnabled) {
            viewModel.refreshAudit(context)
        }
    }

    LifecycleResumeEffect(masterEnabled) {
        if (masterEnabled) {
            viewModel.refreshAudit(context)
        }
        onPauseOrDispose { }
    }

    val filteredApps = remember(auditReport, searchQuery, activeFilter) {
        val base = auditReport?.allEntries.orEmpty()
        val q = searchQuery.trim().lowercase()
        base.filter { entry ->
            val matchesFilter = when (activeFilter) {
                ArtAppFilter.ALL -> true
                ArtAppFilter.NEEDS_OPTIMIZATION ->
                    entry.bucket == OptimizationBucket.NEEDS_OPTIMIZATION ||
                        entry.bucket == OptimizationBucket.DEGRADED
                ArtAppFilter.UP_TO_DATE -> entry.bucket == OptimizationBucket.UP_TO_DATE
                ArtAppFilter.DEGRADED -> entry.bucket == OptimizationBucket.DEGRADED
                ArtAppFilter.FROZEN -> entry.isFrozen
            }
            val matchesQuery = de.mm20.launcher2.comms.search.TelosSearch.matches(q, entry.label, entry.packageName)
            matchesFilter && matchesQuery
        }
    }

    PreferenceScreen(
        title = { Text(stringResource(I18nR.string.art_optimizer_title)) },
        topBarActions = {
            if (masterEnabled) {
                IconButton(
                    onClick = { viewModel.refreshAudit(context) },
                    enabled = !isScanningAudit && !progress.isRunning,
                ) {
                    Icon(
                        painter = painterResource(BaseR.drawable.autorenew_24px),
                        contentDescription = stringResource(I18nR.string.art_optimizer_audit_refresh),
                    )
                }
                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(
                            painter = painterResource(BaseR.drawable.more_vert_24px),
                            contentDescription = null,
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.art_optimizer_btn_force_recompile)) },
                            enabled = !progress.isRunning && privilegedAvailable,
                            onClick = {
                                showOverflowMenu = false
                                viewModel.startForceRecompileAll(
                                    context = context,
                                    selectedProfile = selectedProfile,
                                    skipFrozen = skipFrozenApps,
                                    frozenMode = frozenAppsMode,
                                    fallbackEmpty = fallbackEmptyProf,
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.art_optimizer_btn_reset_all)) },
                            enabled = !progress.isRunning && privilegedAvailable,
                            onClick = {
                                showOverflowMenu = false
                                viewModel.resetAllOptimizations(context)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.art_optimizer_btn_trim_bg)) },
                            enabled = !progress.isRunning && privilegedAvailable,
                            onClick = {
                                showOverflowMenu = false
                                viewModel.trimBgDexopt(context)
                            }
                        )
                    }
                }
            }
        }
    ) {
        item(key = "master_toggle") {
            PreferenceCategory {
                SwitchPreference(
                    title = stringResource(I18nR.string.art_optimizer_master_toggle),
                    summary = stringResource(I18nR.string.art_optimizer_summary),
                    value = masterEnabled,
                    onValueChanged = { viewModel.setMasterEnabled(context, it) }
                )
            }
        }

        if (masterEnabled) {
            if (!privilegedAvailable) {
                item(key = "shizuku_banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(BaseR.drawable.warning_24px),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(24.dp),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(I18nR.string.art_optimizer_shizuku_required_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(I18nR.string.art_optimizer_shizuku_required_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "audit_dashboard") {
                AuditDashboardCard(
                    auditReport = auditReport,
                    isScanning = isScanningAudit,
                    progress = progress,
                    privilegedAvailable = privilegedAvailable,
                    onRefresh = { viewModel.refreshAudit(context) },
                    onSmartOptimize = {
                        viewModel.startSmartOptimization(
                            context = context,
                            selectedProfile = selectedProfile,
                            skipFrozen = skipFrozenApps,
                            frozenMode = frozenAppsMode,
                            fallbackEmpty = fallbackEmptyProf,
                        )
                    },
                    onForceRecompileAll = {
                        viewModel.startForceRecompileAll(
                            context = context,
                            selectedProfile = selectedProfile,
                            skipFrozen = skipFrozenApps,
                            frozenMode = frozenAppsMode,
                            fallbackEmpty = fallbackEmptyProf,
                        )
                    },
                    onCancel = { viewModel.cancelOptimization() },
                )
            }

            item(key = "tradeoff_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(BaseR.drawable.info_24px),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = stringResource(I18nR.string.art_optimizer_warning_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = stringResource(I18nR.string.art_optimizer_warning_pros),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(I18nR.string.art_optimizer_warning_cons),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            item(key = "profile_category") {
                PreferenceCategory(stringResource(I18nR.string.art_optimizer_profile_title)) {
                    ListPreference(
                        title = stringResource(I18nR.string.art_optimizer_profile_title),
                        value = selectedProfile,
                        items = listOf(
                            stringResource(I18nR.string.art_optimizer_profile_speed_profile) to TelosArtOptimizer.PROFILE_SPEED_PROFILE,
                            stringResource(I18nR.string.art_optimizer_profile_speed) to TelosArtOptimizer.PROFILE_SPEED,
                            stringResource(I18nR.string.art_optimizer_profile_everything) to TelosArtOptimizer.PROFILE_EVERYTHING,
                        ),
                        onValueChanged = { if (it != null) viewModel.setProfile(context, it) }
                    )

                    SwitchPreference(
                        title = stringResource(I18nR.string.art_optimizer_fallback_empty_prof),
                        summary = stringResource(I18nR.string.art_optimizer_fallback_empty_prof_summary),
                        value = fallbackEmptyProf,
                        onValueChanged = { viewModel.setFallbackEmptyProfileToSpeed(it) }
                    )

                    SwitchPreference(
                        title = stringResource(I18nR.string.art_optimizer_store_post_install),
                        summary = stringResource(I18nR.string.art_optimizer_store_post_install_summary),
                        value = storePostInstall,
                        onValueChanged = { viewModel.setStorePostInstall(it) }
                    )
                }
            }

            item(key = "frozen_synergy_category") {
                PreferenceCategory(stringResource(I18nR.string.art_optimizer_frozen_category)) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.art_optimizer_frozen_toggle),
                        summary = stringResource(I18nR.string.art_optimizer_frozen_toggle_summary),
                        value = skipFrozenApps,
                        onValueChanged = { viewModel.setSkipFrozenApps(context, it) }
                    )

                    AnimatedVisibility(skipFrozenApps) {
                        Column {
                            ListPreference(
                                title = stringResource(I18nR.string.art_optimizer_frozen_mode_title),
                                value = frozenAppsMode,
                                items = listOf(
                                    stringResource(I18nR.string.art_optimizer_frozen_mode_skip) to TelosArtOptimizer.FROZEN_MODE_SKIP,
                                    stringResource(I18nR.string.art_optimizer_frozen_mode_strip) to TelosArtOptimizer.FROZEN_MODE_STRIP_RESET,
                                ),
                                onValueChanged = { if (it != null) viewModel.setFrozenAppsMode(it) }
                            )

                            if (frozenAppsMode == TelosArtOptimizer.FROZEN_MODE_STRIP_RESET) {
                                OutlinedButton(
                                    onClick = { viewModel.stripFrozenAppsNow(context) },
                                    enabled = !progress.isRunning && privilegedAvailable,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Text(stringResource(I18nR.string.art_optimizer_btn_strip_frozen_now))
                                }
                            }
                        }
                    }
                }
            }

            item(key = "sqlite_category") {
                PreferenceCategory(stringResource(I18nR.string.art_optimizer_sqlite_category)) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.art_optimizer_sqlite_toggle),
                        summary = stringResource(I18nR.string.art_optimizer_sqlite_toggle_summary),
                        value = sqliteEnabled,
                        onValueChanged = { viewModel.setSqliteOptimizeEnabled(it) }
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (sqliteState.isRunning) {
                            Text(
                                text = stringResource(I18nR.string.art_optimizer_sqlite_running_fmt, sqliteState.currentTarget),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else {
                            if (sqliteState.completed) {
                                val formattedBytes = Formatter.formatFileSize(context, sqliteState.bytesReclaimed)
                                Text(
                                    text = stringResource(
                                        I18nR.string.art_optimizer_sqlite_done_fmt,
                                        sqliteState.databasesOptimized,
                                        formattedBytes,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.runSqliteVacuumNow(context) },
                                enabled = !progress.isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(I18nR.string.art_optimizer_sqlite_btn_run))
                            }
                        }
                    }
                }
            }

            item(key = "scheduler_category") {
                PreferenceCategory(stringResource(I18nR.string.art_optimizer_scheduler_title)) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.art_optimizer_scheduler_enable),
                        value = scheduled,
                        onValueChanged = {
                            viewModel.setScheduled(context, it, frequencyDays, requireCharging, requireIdle, requireBatteryNotLow)
                        }
                    )

                    AnimatedVisibility(scheduled) {
                        Column {
                            ListPreference(
                                title = stringResource(I18nR.string.art_optimizer_scheduler_frequency),
                                value = frequencyDays,
                                items = listOf(
                                    stringResource(I18nR.string.art_optimizer_freq_daily) to 1L,
                                    stringResource(I18nR.string.art_optimizer_freq_weekly) to 7L,
                                    stringResource(I18nR.string.art_optimizer_freq_monthly) to 30L,
                                ),
                                onValueChanged = {
                                    if (it != null) {
                                        viewModel.setFrequencyDays(context, it, requireCharging, requireIdle, requireBatteryNotLow)
                                    }
                                }
                            )

                            CheckboxPreference(
                                title = stringResource(I18nR.string.art_optimizer_constraint_charging),
                                value = requireCharging,
                                onValueChanged = {
                                    viewModel.setRequireCharging(context, it, frequencyDays, requireIdle, requireBatteryNotLow)
                                }
                            )

                            CheckboxPreference(
                                title = stringResource(I18nR.string.art_optimizer_constraint_idle),
                                value = requireIdle,
                                onValueChanged = {
                                    viewModel.setRequireIdle(context, it, frequencyDays, requireCharging, requireBatteryNotLow)
                                }
                            )

                            CheckboxPreference(
                                title = stringResource(I18nR.string.art_optimizer_constraint_battery_low),
                                value = requireBatteryNotLow,
                                onValueChanged = {
                                    viewModel.setRequireBatteryNotLow(context, it, frequencyDays, requireCharging, requireIdle)
                                }
                            )

                            CheckboxPreference(
                                title = stringResource(I18nR.string.art_optimizer_constraint_power_saver),
                                value = skipPowerSave,
                                onValueChanged = { viewModel.setSkipPowerSave(it) }
                            )
                        }
                    }
                }
            }

            item(key = "per_app_header") {
                ArtOptimizerAppSearch(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    activeFilter = activeFilter,
                    onFilterChange = { activeFilterName = it.name },
                )
            }

            itemsIndexed(
                items = filteredApps,
                key = { index, appEntry -> "app_item_${appEntry.packageName}_$index" },
            ) { _, appEntry ->
                AuditedAppRow(
                    entry = appEntry,
                    benchmark = benchmarkRecords[appEntry.packageName],
                    onClick = { viewModel.selectApp(context, appEntry) },
                )
            }
        }
    }

    val currentSelected = selectedApp
    if (currentSelected != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { viewModel.selectApp(context, null) },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            PerAppInspectorSheetContent(
                entry = currentSelected,
                diagnostic = selectedAppDiag,
                benchmarkRecord = benchmarkRecords[currentSelected.packageName],
                isBenchmarking = isBenchmarking,
                benchmarkError = benchmarkError,
                isCompiling = isSingleAppBusy,
                selectedProfile = selectedProfile,
                privilegedAvailable = privilegedAvailable,
                onBenchmark = {
                    viewModel.runBenchmarkForApp(
                        context = context,
                        packageName = currentSelected.packageName,
                        currentFilter = currentSelected.currentFilter,
                    )
                },
                onClearBenchmark = { viewModel.clearBenchmarkScore(currentSelected.packageName) },
                onCompileSelectedProfile = {
                    viewModel.compileSingleApp(
                        context = context,
                        packageName = currentSelected.packageName,
                        targetProfile = selectedProfile,
                        fallbackEmpty = fallbackEmptyProf,
                    )
                },
                onCompileFullSpeed = {
                    viewModel.compileSingleApp(
                        context = context,
                        packageName = currentSelected.packageName,
                        targetProfile = TelosArtOptimizer.PROFILE_SPEED,
                        fallbackEmpty = false,
                    )
                },
                onResetApp = {
                    viewModel.compileSingleApp(
                        context = context,
                        packageName = currentSelected.packageName,
                        targetProfile = TelosArtOptimizer.PROFILE_RESET,
                        fallbackEmpty = false,
                    )
                },
            )
        }
    }
}
