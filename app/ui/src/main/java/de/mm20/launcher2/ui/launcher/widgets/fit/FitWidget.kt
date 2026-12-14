package de.mm20.launcher2.ui.launcher.widgets.fit

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.fit.FitDiary
import de.mm20.launcher2.ui.fit.FitDailySteps
import de.mm20.launcher2.ui.fit.FitStepCounter
import de.mm20.launcher2.ui.fit.fitWidgetSteps
import de.mm20.launcher2.ui.fit.LoggedMeal
import de.mm20.launcher2.widgets.FitWidget
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

@Composable
fun FitWidget(widget: FitWidget) {
    val context = LocalContext.current
    val today by remember(context) { FitDiary.dayChanges(context.applicationContext) }
        .collectAsState(initial = FitDiary.today())
    val meals by remember(context) { FitDiary.mealChanges(context.applicationContext) }
        .collectAsState(initial = remember(context) { FitDiary.loadMeals(context) })
    val foods = meals.filter { it.day == today && !it.isSupplement }
    val kcal = foods.sumOf { it.calories }
    val goals by remember(context) { FitDiary.widgetGoalChanges(context.applicationContext) }
        .collectAsState(initial = remember(context) { FitDiary.loadGoals(context) })
    val water by remember(context) { FitDiary.waterChanges(context.applicationContext) }
        .collectAsState(initial = FitDiary.loadWater(context))
    val initialSteps = remember(context, today) { FitDiary.loadSteps(context, today) }
    var localSteps by remember(today) { mutableIntStateOf(initialSteps) }
    val observedSteps by remember(context) { FitDiary.stepChanges(context.applicationContext) }
        .collectAsState(initial = FitDailySteps(today, initialSteps))
    val steps = fitWidgetSteps(today, observedSteps, localSteps)
    val currentSteps by rememberUpdatedState(steps)
    val week = remember(meals) {
        meals.filter { !it.isSupplement }.groupBy { it.day }
            .mapValues { e -> e.value.sumOf { it.calories }.toFloat() }
            .toList().sortedBy { it.first }.takeLast(7)
    }
    val weights by remember(context) { FitDiary.weightChanges(context.applicationContext) }
        .collectAsState(initial = remember(context) { FitDiary.loadWeightLog(context) })
    val intake = remember(meals) {
        meals.filter { !it.isSupplement }.groupBy { it.day }.mapValues { e -> e.value.sumOf { it.calories } }
    }
    val tdee = remember(intake, weights) { FitDiary.adaptiveExpenditure(intake, weights) }

    DisposableEffect(context, today) {
        val sm = runCatching { context.getSystemService(SensorManager::class.java) }.getOrNull()
        val sensor = runCatching {
            sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: sm?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        }.getOrNull()
        val sensorDay = today
        val counter = FitStepCounter()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val ev = event ?: return
                if (FitDiary.today() != sensorDay) return
                val latestSteps = maxOf(currentSteps, localSteps)
                val recorded = when (ev.sensor.type) {
                    Sensor.TYPE_STEP_COUNTER -> {
                        val total = ev.values.firstOrNull() ?: return
                        val fallback = counter.count(sensorDay, total, latestSteps)
                        runCatching { FitDiary.recordStepCounter(context, total, ev.timestamp, sensorDay) }
                            .getOrDefault(fallback)
                    }
                    Sensor.TYPE_STEP_DETECTOR -> {
                        val fallback = (latestSteps.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        runCatching { FitDiary.recordStepDetector(context, ev.timestamp, sensorDay) }
                            .getOrDefault(fallback)
                    }
                    else -> return
                }
                localSteps = maxOf(latestSteps, recorded)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val registered = runCatching {
            sensor != null && sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI) == true
        }.getOrDefault(false)
        onDispose { if (registered) runCatching { sm?.unregisterListener(listener) } }
    }

    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(stringResource(I18nR.string.fit_steps), style = MaterialTheme.typography.labelMedium)
                Text("$steps", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TelosCyber.NeonGreen)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(I18nR.string.fit_calories), style = MaterialTheme.typography.labelMedium)
                Text("$kcal / ${goals.calories}", style = MaterialTheme.typography.titleMedium, color = TelosCyber.NeonCyan)
                Text(stringResource(I18nR.string.fit_tdee, tdee), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (week.size >= 2) {
            CalorieSparkline(week.map { it.second }, TelosCyber.NeonCyan)
        }
        Text("${stringResource(I18nR.string.fit_water)}  $water / ${goals.waterMl} ml", style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                FitDiary.adjustWater(context, 250)
            }) { Text(stringResource(I18nR.string.fit_widget_water)) }
            FilledTonalButton(onClick = {
                val snack = LoggedMeal(name = context.getString(I18nR.string.fit_quick_snack), calories = 100, protein = 2f, carbs = 12f, fat = 4f, category = "snack")
                FitDiary.updateMeals(context) { it + snack }
            }) { Text(stringResource(I18nR.string.fit_widget_food)) }
            TextButton(onClick = {
                val intent = SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }) { Text(stringResource(I18nR.string.fit_title)) }
        }
    }
}

@Composable
private fun CalorieSparkline(values: List<Float>, color: Color) {
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - (v / max) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - (v / max) * size.height
            drawCircle(color, radius = 5.dp.toPx(), center = Offset(x, y))
        }
    }
}
