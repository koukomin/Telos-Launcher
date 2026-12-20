package de.mm20.launcher2.ui.weather

import android.app.Application
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import de.mm20.launcher2.weather.R as WeatherR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class WeatherNotificationViewsTest {
    @Test fun expandedRemoteViewInflatesAndRendersSeparateHours() {
        val context = RuntimeEnvironment.getApplication()
        val views = RemoteViews(context.packageName, WeatherR.layout.weather_notification_expanded)
        views.setTextViewText(WeatherR.id.weather_notif_title, "10° - Athens")
        for (time in listOf("20:00", "21:00")) {
            val hour = RemoteViews(context.packageName, WeatherR.layout.weather_notification_hour)
            hour.setTextViewText(WeatherR.id.weather_hour_time, time)
            views.addView(WeatherR.id.weather_notif_hours, hour)
        }
        val metric = RemoteViews(context.packageName, WeatherR.layout.weather_notification_value)
        metric.setTextViewCompoundDrawablesRelative(WeatherR.id.weather_metric_value,
            de.mm20.launcher2.base.R.drawable.air_20px, 0, 0, 0)
        metric.setTextViewText(WeatherR.id.weather_metric_value, "8 km/h")
        views.addView(WeatherR.id.weather_notif_values, metric)
        views.setViewVisibility(WeatherR.id.weather_notif_refresh, android.view.View.VISIBLE)
        views.setViewVisibility(WeatherR.id.weather_notif_settings, android.view.View.VISIBLE)
        val result = views.apply(context, FrameLayout(context))
        assertEquals("10° - Athens", result.findViewById<TextView>(WeatherR.id.weather_notif_title).text.toString())
        assertEquals("8 km/h", result.findViewById<TextView>(WeatherR.id.weather_metric_value).text.toString())
        assertEquals(android.view.View.VISIBLE, result.findViewById<android.view.View>(WeatherR.id.weather_notif_settings).visibility)
        assertEquals(android.view.View.VISIBLE, result.findViewById<android.view.View>(WeatherR.id.weather_notif_refresh).visibility)
        val hours = result.findViewById<LinearLayout>(WeatherR.id.weather_notif_hours)
        assertEquals(2, hours.childCount)
        assertEquals("21:00", hours.getChildAt(1).findViewById<TextView>(WeatherR.id.weather_hour_time).text.toString())
        val badge = result.findViewById<android.widget.ImageView>(WeatherR.id.weather_notif_brand)
        assertNotNull(badge.drawable)
        assertEquals(context.getString(de.mm20.launcher2.i18n.R.string.widget_name_weather), badge.contentDescription)
        assertNotNull(result.findViewById<android.widget.ImageView>(WeatherR.id.weather_notif_icon))
    }
}
