package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.theme.style.telos
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

@Composable
internal fun fitFastingPlanLabel(plan: FitFastingPlan): String = stringResource(
    when (plan) {
        FitFastingPlan.FourteenTen -> I18nR.string.fit_fasting_plan_14_10
        FitFastingPlan.SixteenEight -> I18nR.string.fit_fasting_plan_16_8
        FitFastingPlan.EighteenSix -> I18nR.string.fit_fasting_plan_18_6
        FitFastingPlan.FiveTwo -> I18nR.string.fit_fasting_plan_5_2
        FitFastingPlan.Custom -> I18nR.string.fit_fasting_plan_custom
    },
)

@Composable
private fun fitFastingDayLabel(isoDay: Int): String = stringResource(
    when (isoDay) {
        1 -> I18nR.string.fit_fasting_day_mon
        2 -> I18nR.string.fit_fasting_day_tue
        3 -> I18nR.string.fit_fasting_day_wed
        4 -> I18nR.string.fit_fasting_day_thu
        5 -> I18nR.string.fit_fasting_day_fri
        6 -> I18nR.string.fit_fasting_day_sat
        else -> I18nR.string.fit_fasting_day_sun
    },
)

private fun fitFastingDateTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))

/**
 * Fasting timer card shown in Nutrition insights. Replaces the old single
 * start/elapsed button; the pre-start warning dialog is kept.
 */
@Composable
internal fun FitFastingCard(viewModel: FitViewModel) {
    val context = LocalContext.current
    val config by viewModel.fastingConfig.collectAsStateWithLifecycle()
    val session by viewModel.fastingSession.collectAsStateWithLifecycle()
    val history by viewModel.fastingHistory.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showWarning by remember { mutableStateOf(false) }

    LaunchedEffect(session) {
        while (session != null) {
            now = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    val zone = remember { ZoneId.systemDefault() }
    val today = remember(now) { LocalDate.now(zone) }
    val phase = FitFastingMath.phase(session, now)
    val streak = remember(history, today) { FitFastingMath.streak(history, today, zone) }

    val borderWidth = MaterialTheme.telos.shapeTokens.borderWidth
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (borderWidth > 0.dp) BorderStroke(borderWidth, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(I18nR.string.fit_fasting_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(I18nR.string.fit_fasting_disclaimer),
                style = MaterialTheme.typography.bodySmall,
            )

            if (session == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitFastingPlan.entries.forEach { plan ->
                        val label = fitFastingPlanLabel(plan)
                        FilterChip(
                            selected = config.plan == plan,
                            onClick = { viewModel.setFastingConfig(context, config.copy(plan = plan)) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                if (config.plan == FitFastingPlan.Custom) {
                    FitFastingHourStepper(
                        label = stringResource(
                            I18nR.string.fit_fasting_custom_fast, config.customFastingMinutes / 60,
                        ),
                        onDecrease = {
                            viewModel.setFastingConfig(
                                context,
                                config.copy(customFastingMinutes = config.customFastingMinutes - 60),
                            )
                        },
                        onIncrease = {
                            viewModel.setFastingConfig(
                                context,
                                config.copy(customFastingMinutes = config.customFastingMinutes + 60),
                            )
                        },
                    )
                    FitFastingHourStepper(
                        label = stringResource(
                            I18nR.string.fit_fasting_custom_eat, config.customEatingMinutes / 60,
                        ),
                        onDecrease = {
                            viewModel.setFastingConfig(
                                context,
                                config.copy(customEatingMinutes = config.customEatingMinutes - 60),
                            )
                        },
                        onIncrease = {
                            viewModel.setFastingConfig(
                                context,
                                config.copy(customEatingMinutes = config.customEatingMinutes + 60),
                            )
                        },
                    )
                }
                if (config.plan == FitFastingPlan.FiveTwo) {
                    Text(
                        stringResource(I18nR.string.fit_fasting_five_two_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..7).forEach { isoDay ->
                            val label = fitFastingDayLabel(isoDay)
                            FilterChip(
                                selected = isoDay in config.fiveTwoDays,
                                onClick = {
                                    val days = if (isoDay in config.fiveTwoDays) {
                                        config.fiveTwoDays - isoDay
                                    } else {
                                        config.fiveTwoDays + isoDay
                                    }
                                    viewModel.setFastingConfig(context, config.copy(fiveTwoDays = days))
                                },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Text(
                        stringResource(
                            I18nR.string.fit_fasting_five_two_week,
                            FitFastingMath.fiveTwoCompletedThisWeek(history, today, zone),
                            FitFastingPlan.FiveTwo.weeklyFastDays,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (FitFastingMath.isFiveTwoDay(config, today)) {
                        Text(
                            stringResource(I18nR.string.fit_fasting_five_two_today),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        FitFastingMath.nextFiveTwoDay(config, today)?.let { next ->
                            Text(
                                stringResource(
                                    I18nR.string.fit_fasting_five_two_next,
                                    fitFastingDayLabel(next.dayOfWeek.value),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                Button(
                    onClick = { showWarning = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.fit_fasting_start)) }
            } else {
                val active = requireNotNull(session)
                val elapsed = FitFastingMath.formatDuration(FitFastingMath.elapsedMillis(active, now))
                val remaining = FitFastingMath.formatDuration(FitFastingMath.remainingMillis(active, now))
                val progress = FitFastingMath.progress(active, now)
                val progressLabel = stringResource(
                    I18nR.string.fit_fasting_progress_a11y, (progress * 100).toInt(), elapsed, remaining,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.semantics { contentDescription = progressLabel },
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(
                                when (phase) {
                                    FitFastingPhase.EatingWindow -> I18nR.string.fit_fasting_phase_eating
                                    FitFastingPhase.Complete -> I18nR.string.fit_fasting_phase_complete
                                    else -> I18nR.string.fit_fasting_phase_fasting
                                },
                            ) + " · " + fitFastingPlanLabel(active.plan),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(stringResource(I18nR.string.fit_fasting_elapsed, elapsed))
                        if (phase == FitFastingPhase.Fasting) {
                            Text(stringResource(I18nR.string.fit_fasting_remaining, remaining))
                            Text(
                                stringResource(I18nR.string.fit_fasting_ends_at, fitFastingDateTime(active.fastEndMillis)),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (phase == FitFastingPhase.EatingWindow) {
                            Text(
                                stringResource(
                                    I18nR.string.fit_fasting_remaining,
                                    FitFastingMath.formatDuration(
                                        FitFastingMath.eatingRemainingMillis(active, now),
                                    ),
                                ),
                            )
                            Text(
                                stringResource(
                                    I18nR.string.fit_fasting_eating_until,
                                    fitFastingDateTime(active.eatingEndMillis),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            stringResource(I18nR.string.fit_fasting_started_at, fitFastingDateTime(active.startMillis)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    stringResource(I18nR.string.fit_fasting_adjust),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val earlier = stringResource(I18nR.string.fit_fasting_adjust_minus_hour)
                    val later = stringResource(I18nR.string.fit_fasting_adjust_plus_hour)
                    OutlinedButton(
                        onClick = { viewModel.adjustFastingStart(context, -3_600_000L) },
                        modifier = Modifier.heightIn(min = 48.dp)
                            .semantics { contentDescription = earlier },
                    ) { Text("−1h", modifier = Modifier.clearAndSetSemantics {}) }
                    OutlinedButton(
                        onClick = { viewModel.adjustFastingStart(context, 3_600_000L) },
                        modifier = Modifier.heightIn(min = 48.dp)
                            .semantics { contentDescription = later },
                    ) { Text("+1h", modifier = Modifier.clearAndSetSemantics {}) }
                    Button(
                        onClick = { viewModel.endFasting(context) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(I18nR.string.fit_fasting_end)) }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(I18nR.string.fit_fasting_reminder), Modifier.weight(1f))
                Switch(
                    checked = config.reminderEnabled,
                    onCheckedChange = {
                        viewModel.setFastingConfig(context, config.copy(reminderEnabled = it))
                    },
                )
            }

            if (streak > 0) {
                Text(stringResource(I18nR.string.fit_fasting_streak, streak))
            }
            Text(
                stringResource(I18nR.string.fit_fasting_history),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            if (history.isEmpty()) {
                Text(
                    stringResource(I18nR.string.fit_fasting_no_history),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                history.take(7).forEach { record ->
                    Text(
                        stringResource(
                            I18nR.string.fit_fasting_history_item,
                            fitFastingDateTime(record.endMillis),
                            FitFastingMath.formatDuration(record.elapsedMinutes * 60_000L),
                            stringResource(
                                if (record.completed) {
                                    I18nR.string.fit_fasting_completed
                                } else {
                                    I18nR.string.fit_fasting_ended_early
                                },
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }

    if (showWarning) {
        AlertDialog(
            onDismissRequest = { showWarning = false },
            containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
            title = { Text(stringResource(I18nR.string.fit_fast_warning_title)) },
            text = { Text(stringResource(I18nR.string.fit_fast_warning_body)) },
            confirmButton = {
                TextButton(onClick = { showWarning = false; viewModel.startFasting(context) }) {
                    Text(stringResource(I18nR.string.fit_fasting_start))
                }
            },
            dismissButton = {
                TextButton(onClick = { showWarning = false }) {
                    Text(stringResource(I18nR.string.fit_fast_not_for_me))
                }
            },
        )
    }
}

@Composable
private fun FitFastingHourStepper(label: String, onDecrease: () -> Unit, onIncrease: () -> Unit) {
    val decrease = stringResource(I18nR.string.fit_fasting_decrease)
    val increase = stringResource(I18nR.string.fit_fasting_increase)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(
            onClick = onDecrease,
            modifier = Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = "$decrease: $label" },
        ) { Text("−", modifier = Modifier.clearAndSetSemantics {}) }
        OutlinedButton(
            onClick = onIncrease,
            modifier = Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = "$increase: $label" },
        ) { Text("+", modifier = Modifier.clearAndSetSemantics {}) }
    }
}
