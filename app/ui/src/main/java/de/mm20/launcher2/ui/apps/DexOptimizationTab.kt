package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.appmanagement.art.OptimizationBucket
import de.mm20.launcher2.appmanagement.art.StartupAuditReport
import android.os.Process
import de.mm20.launcher2.freeze.AppControlHistory
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.TelosRadialGauge
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.art.ArtOptimizerRoute
import de.mm20.launcher2.ui.settings.art.ArtOptimizerViewModel
import org.koin.compose.koinInject

@Composable
fun DexOptimizationTab() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val vm: ArtOptimizerViewModel = viewModel()
    val history: AppControlHistory = koinInject()
    val auditReport = vm.auditReport.collectAsState().value
    val isScanning = vm.isScanningAudit.collectAsState().value
    val progress = vm.progress.collectAsState().value

    LaunchedEffect(Unit) {
        vm.refreshAudit(context)
    }

    DexOptimizationTabContent(
        auditReport = auditReport,
        isScanning = isScanning,
        isRunning = progress.isRunning,
        onOptimize = { vm.startSmartOptimization(context, "speed-profile", true, "reset", true) },
        onTrim = { vm.trimBgDexopt(context) },
        onAdvanced = { backStack.add(ArtOptimizerRoute) },
        onOptimizeApp = { pkg ->
            val label = auditReport?.allEntries?.firstOrNull { it.packageName == pkg }?.label ?: pkg
            history.recordArtOptimize(pkg, label, Process.myUid() / 100000)
            vm.compileSingleApp(context, pkg, "speed-profile", true)
        },
    )
}

@Composable
internal fun DexOptimizationTabContent(
    auditReport: StartupAuditReport?,
    isScanning: Boolean,
    isRunning: Boolean,
    onOptimize: () -> Unit,
    onTrim: () -> Unit,
    onAdvanced: () -> Unit,
    onOptimizeApp: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .telosTechCard(borderColor = TelosCyber.NeonCyan)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val totalApps = auditReport?.allEntries?.size ?: 0
                    val optimizedApps = auditReport?.upToDate?.size ?: 0
                    val pct = if (totalApps > 0) (optimizedApps.toFloat() / totalApps) else 0f

                    TelosRadialGauge(
                        progress = pct,
                        valueText = "${(pct * 100).toInt()}%",
                        labelText = stringResource(I18nR.string.apps_dex_optimized_label),
                        accentColor = TelosCyber.NeonCyan,
                        modifier = Modifier.size(110.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = stringResource(I18nR.string.apps_dex_optimized_count, optimizedApps, totalApps),
                        style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOptimize,
                            enabled = !isScanning && !isRunning,
                            colors = ButtonDefaults.buttonColors(containerColor = TelosCyber.NeonCyan)
                        ) {
                            Icon(painterResource(BaseR.drawable.settings_backup_restore_24px), contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(I18nR.string.apps_dex_speed_profile),
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        OutlinedButton(
                            onClick = onTrim,
                            enabled = !isScanning && !isRunning
                        ) {
                            Text(stringResource(I18nR.string.apps_dex_trim_bg))
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onAdvanced,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(I18nR.string.preference_category_advanced))
                }
            }

            auditReport?.allEntries?.let { appsList ->
                itemsIndexed(appsList, key = { index, app -> "${app.packageName}_$index" }) { _, app ->
                    val isUpToDate = app.bucket == OptimizationBucket.UP_TO_DATE
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .telosTechCard(borderColor = if (isUpToDate) TelosCyber.NeonGreen else TelosCyber.NeonOrange, alpha = 0.4f)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(app.label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            TelosDotMatrixText(
                                text = if (isUpToDate) "DEXOPT: ${app.currentFilter.uppercase()} [VERIFIED]" else "DEXOPT: ${app.currentFilter.uppercase()} [NEEDS OPTIMIZATION]",
                                fontSize = 10.sp,
                                color = if (isUpToDate) TelosCyber.NeonGreen else TelosCyber.NeonOrange
                            )
                        }

                        IconButton(
                            onClick = { onOptimizeApp(app.packageName) },
                            enabled = !isRunning
                        ) {
                            Icon(
                                painter = painterResource(BaseR.drawable.play_arrow_24px),
                                contentDescription = stringResource(I18nR.string.apps_batch_optimize),
                                tint = TelosCyber.NeonCyan
                            )
                        }
                    }
                }
            }
        }
    }
}
