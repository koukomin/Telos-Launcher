package de.mm20.launcher2.ui.fit

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.feature.fit.R
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/**
 * System home-screen widget (steps / calories / water / streak), complementing
 * the in-launcher Compose Fit widget. RemoteViews only — no Glance dependency.
 * Reads through existing repository/diary APIs; writes only via the water
 * quick-add broadcast. Values are today's local data, shown on the user's own
 * home screen at their request by placing the widget.
 */
class FitHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val snapshot = runCatching { loadSnapshot(context.applicationContext) }
                    .getOrNull()
                appWidgetIds.forEach { id ->
                    appWidgetManager.updateAppWidget(
                        id, buildViews(context.applicationContext, snapshot),
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Ask the system to refresh every placed Fit widget (e.g. after +250 ml). */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, FitHomeWidgetProvider::class.java),
            )
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, FitHomeWidgetProvider::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }

        internal suspend fun loadSnapshot(context: Context): FitDaySnapshot = withContext(Dispatchers.IO) {
            val today = FitDiary.today()
            val goals = FitDiary.loadGoals(context)
            val repository = FitJournalRepository.get(context)
            // Do not display or share a fabricated zero when storage is unavailable.
            val (water, days) = checkNotNull(withTimeoutOrNull(5_000L) {
                repository.observeWater(today).first() to repository.observeDays().first()
            }) { "Fit widget snapshot timed out" }
            FitDaySnapshot(
                steps = FitDiary.loadSteps(context, today),
                stepGoal = goals.stepGoal,
                kcal = days[today] ?: 0,
                kcalGoal = goals.calories,
                waterMl = water,
                waterGoalMl = goals.waterMl,
                streakDays = FitEnergy.streak(days.keys, today),
            )
        }

        internal fun buildViews(context: Context, snapshot: FitDaySnapshot?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_fit_home)
            val openFit = PendingIntent.getActivity(
                context, 1201,
                SettingsDeepLinkContract
                    .virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val addWater = PendingIntent.getBroadcast(
                context, 1202,
                Intent(context, FitDailyReminderReceiver::class.java)
                    .setAction(FitDailyReminders.ACTION_ADD_WATER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_fit_root, openFit)
            views.setOnClickPendingIntent(R.id.widget_fit_water_button, addWater)
            views.setTextViewText(
                R.id.widget_fit_water_button,
                context.getString(I18nR.string.fit_widget_water),
            )
            if (snapshot == null) {
                views.setTextViewText(
                    R.id.widget_fit_summary,
                    context.getString(I18nR.string.fit_widget_unavailable),
                )
                return views
            }
            views.setTextViewText(
                R.id.widget_fit_steps,
                context.getString(
                    I18nR.string.fit_widget_steps_value,
                    snapshot.steps, snapshot.stepGoal,
                ),
            )
            views.setTextViewText(
                R.id.widget_fit_kcal,
                context.getString(
                    I18nR.string.fit_widget_kcal_value,
                    snapshot.kcal, snapshot.kcalGoal,
                ),
            )
            views.setTextViewText(
                R.id.widget_fit_water,
                context.getString(
                    I18nR.string.fit_widget_water_value,
                    snapshot.waterMl, snapshot.waterGoalMl,
                ),
            )
            views.setTextViewText(
                R.id.widget_fit_streak,
                if (snapshot.streakDays > 0) {
                    context.getString(I18nR.string.fit_widget_streak_value, snapshot.streakDays)
                } else {
                    context.getString(I18nR.string.fit_widget_streak_none)
                },
            )
            views.setProgressBar(
                R.id.widget_fit_steps_bar, 100,
                (snapshot.stepsFraction * 100).toInt(), false,
            )
            views.setProgressBar(
                R.id.widget_fit_water_bar, 100,
                (snapshot.waterFraction * 100).toInt(), false,
            )
            // One spoken summary for TalkBack instead of four fragments.
            views.setContentDescription(
                R.id.widget_fit_root,
                context.getString(
                    I18nR.string.fit_widget_description,
                    snapshot.steps, snapshot.stepGoal,
                    snapshot.kcal, snapshot.kcalGoal,
                    snapshot.waterMl, snapshot.waterGoalMl,
                    snapshot.streakDays,
                ),
            )
            return views
        }
    }
}
