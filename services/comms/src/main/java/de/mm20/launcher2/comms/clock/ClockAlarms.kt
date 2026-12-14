package de.mm20.launcher2.comms.clock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.time.ZonedDateTime
import de.mm20.launcher2.base.containedScope
import kotlinx.coroutines.*

/** One-shot alarms. Persist before scheduling so process death and updates do not lose them. */
data class ClockAlarm(
    val id: Int = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
    val hour: Int = 7,
    val minute: Int = 0,
    val enabled: Boolean = true,
    val label: String = "",
    val soundUri: String = "",
    val soundName: String = "",
)

internal data class ClockScheduleChanges(val cancelIds: List<Int>, val schedule: List<ClockAlarm>)

// INVARIANT: Viewing an alarm or editing another entry must not move an already scheduled alarm.
internal fun clockScheduleChanges(previous: List<ClockAlarm>, current: List<ClockAlarm>): ClockScheduleChanges {
    val before = previous.associateBy { it.id }
    val after = current.associateBy { it.id }
    return ClockScheduleChanges(
        cancelIds = previous.filter { it.enabled && after[it.id]?.enabled != true }.map { it.id },
        schedule = current.filter { alarm ->
            val old = before[alarm.id]
            alarm.enabled && (old == null || !old.enabled || old.hour != alarm.hour || old.minute != alarm.minute)
        },
    )
}

object ClockAlarms {
    private fun prefs(context: Context) = context.getSharedPreferences("telos_clock_alarms", Context.MODE_PRIVATE)
    @Synchronized
    fun load(context: Context): List<ClockAlarm> = runCatching {
        val array = JSONArray(prefs(context).getString("alarms", "[]"))
        (0 until array.length()).map { i -> array.getJSONObject(i).let {
            ClockAlarm(it.getInt("id"), it.getInt("hour"), it.getInt("minute"), it.optBoolean("enabled", true),
                it.optString("label"), it.optString("uri"), it.optString("sound"))
        }}
    }.getOrDefault(emptyList())

    fun canSchedule(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    @Synchronized
    fun save(context: Context, alarms: List<ClockAlarm>) {
        val previous = load(context)
        val array = JSONArray().apply { alarms.forEach { alarm -> put(JSONObject().apply {
            put("id", alarm.id); put("hour", alarm.hour); put("minute", alarm.minute)
            put("enabled", alarm.enabled); put("label", alarm.label); put("uri", alarm.soundUri); put("sound", alarm.soundName)
        }) } }
        check(prefs(context).edit().putString("alarms", array.toString()).commit()) { "Alarm persistence failed" }
        val changes = clockScheduleChanges(previous, alarms)
        val manager = context.getSystemService(AlarmManager::class.java)
        changes.cancelIds.forEach { manager.cancel(pending(context, it)) }
        schedule(context, changes.schedule)
    }

    @Synchronized
    fun restoreSchedule(context: Context) {
        schedule(context, load(context).filter { it.enabled })
    }

    private fun schedule(context: Context, alarms: List<ClockAlarm>) {
        if (alarms.isEmpty() || !canSchedule(context)) return
        val manager = context.getSystemService(AlarmManager::class.java)
        alarms.forEach { alarm ->
            val now = ZonedDateTime.now()
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(nextOccurrence(now, alarm.hour, alarm.minute), PendingIntent.getActivity(context, 7141, context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)), pending(context, alarm.id))
        }
    }

    /** Atomic read/modify/write shared by the UI and receiver. Call only from an IO dispatcher. */
    @Synchronized
    fun update(context: Context, transform: (List<ClockAlarm>) -> List<ClockAlarm>): List<ClockAlarm> {
        val updated = transform(load(context))
        save(context, updated)
        return updated
    }

    fun nextOccurrence(now: ZonedDateTime, hour: Int, minute: Int): Long {
        val time = LocalTime.of(hour, minute)
        val today = now.toLocalDate()
        val local = today.atTime(time)
        val zone = now.zone
        val nowInstant = now.toInstant()
        // A repeated wall time can still occur at its second offset. Resolve tomorrow independently
        // so today's spring-forward adjustment does not shift tomorrow's alarm by an hour.
        val offsets = zone.rules.getValidOffsets(local)
        val candidates = if (offsets.isEmpty()) listOf(local.atZone(zone).toInstant())
            else offsets.map(local::toInstant).sorted()
        return (candidates.firstOrNull { it.isAfter(nowInstant) }
            ?: today.plusDays(1).atTime(time).atZone(zone).toInstant()).toEpochMilli()
    }

    private fun pending(context: Context, id: Int) = PendingIntent.getBroadcast(context, id,
        Intent(context, ClockAlarmReceiver::class.java).setAction("telos.clock.FIRE").putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class ClockAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        val action = intent.action
        val id = intent.getIntExtra("id", -1)
        scope.launch {
            try {
                withTimeout(9_000) {
                    runInterruptible {
                        if (action != "telos.clock.FIRE") {
                            ClockAlarms.restoreSchedule(appContext)
                        } else {
                            val alarm = ClockAlarms.load(appContext).firstOrNull { it.id == id && it.enabled }
                            if (alarm != null) {
                                // Start sound before disk persistence and rescheduling other alarms.
                                ContextCompat.startForegroundService(appContext, Intent(appContext, ClockAlarmService::class.java)
                                    .putExtra("label", alarm.label).putExtra("uri", alarm.soundUri))
                                ClockAlarms.update(appContext) { alarms -> alarms.map { if (it.id == id) it.copy(enabled = false) else it } }
                            }
                        }
                    }
                }
            } finally { pending.finish() }
        }
    }
    companion object {
        private val scope = containedScope(Dispatchers.IO.limitedParallelism(1))
    }
}
