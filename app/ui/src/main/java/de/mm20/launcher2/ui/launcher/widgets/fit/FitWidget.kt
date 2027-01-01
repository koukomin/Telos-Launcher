package de.mm20.launcher2.ui.launcher.widgets.fit

import de.mm20.launcher2.services.health.FitHealthSharing

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import de.mm20.launcher2.ui.fit.FitJournalRepository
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
import de.mm20.launcher2.ui.fit.FitNutritionFacts
import de.mm20.launcher2.ui.fit.FitDiary
import de.mm20.launcher2.ui.fit.LoggedMeal
import de.mm20.launcher2.widgets.FitWidget
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

@Composable
fun FitWidget(widget: FitWidget) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val today = FitDiary.today()
    val repository = remember(context) { FitJournalRepository.get(context) }
    var storageError by remember { mutableStateOf(false) }
    val intake by remember(repository) {
        repository.observeDays().catch { storageError = true; emit(emptyMap()) }
    }.collectAsStateWithLifecycle(emptyMap())
    val meals by remember(repository, today) { repository.observeDay(today).catch { storageError = true; emit(emptyList()) } }
        .collectAsStateWithLifecycle(emptyList())
    val caloriesComplete = remember(meals) { FitNutritionFacts.caloriesComplete(meals) }
    val kcal = intake[today] ?: 0
    val scope = rememberCoroutineScope()
    val goals = remember(tick) { FitDiary.loadGoals(context) }
    val water by remember(repository, today) { repository.observeWater(today).catch { storageError = true; emit(0) } }
        .collectAsStateWithLifecycle(0)
    var steps by remember { mutableIntStateOf(FitDiary.loadSteps(context)) }
    val week = remember(intake) { intake.entries.take(7).asReversed().map { it.value.toFloat() } }
    val weights = remember(tick) { FitDiary.loadWeightLog(context) }
    val tdee = remember(tick) { FitDiary.adaptiveExpenditure(intake, weights) }

    DisposableEffect(context) {
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        var base = -1f
        var lastWidgetRefresh = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val total = event?.values?.firstOrNull() ?: return
                if (base < 0f) base = total - steps
                val daily = (total - base).toInt().coerceAtLeast(0)
                steps = daily
                FitDiary.saveSteps(context, daily)
                val now = android.os.SystemClock.elapsedRealtime()
                if (lastWidgetRefresh == 0L || now - lastWidgetRefresh >= 60_000L) {
                    lastWidgetRefresh = now
                    de.mm20.launcher2.ui.fit.FitHomeWidgetProvider.refresh(context)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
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
        if (!caloriesComplete) Text(stringResource(I18nR.string.fit_facts_known), style = MaterialTheme.typography.bodySmall)
        if (week.size >= 2 && caloriesComplete) {
            CalorieSparkline(week, TelosCyber.NeonCyan)
        }
        if (storageError) Text(stringResource(I18nR.string.pdft_error_title))
        Text("${stringResource(I18nR.string.fit_water)}  $water / ${goals.waterMl} ml", style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                scope.launch {
                    try {
                        repository.changeWater(today, 250)
                        de.mm20.launcher2.ui.fit.FitHomeWidgetProvider.refresh(context)
                        tick++
                        storageError = false
                        FitHealthSharing.tryFlush(context.applicationContext, repository)
                    } catch (e: CancellationException) { throw e }
                      catch (_: Exception) { storageError = true }
                }
            }) { Text(stringResource(I18nR.string.fit_widget_water)) }
            FilledTonalButton(onClick = {
                val snack = LoggedMeal(name = context.getString(I18nR.string.fit_quick_snack), calories = 100, protein = 2f, carbs = 12f, fat = 4f, category = "snack")
                scope.launch {
                    try {
                        repository.addWidgetMeal(snack)
                        de.mm20.launcher2.ui.fit.FitHomeWidgetProvider.refresh(context)
                        storageError = false
                    } catch (e: CancellationException) { throw e }
                      catch (_: Exception) { storageError = true }
                }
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
