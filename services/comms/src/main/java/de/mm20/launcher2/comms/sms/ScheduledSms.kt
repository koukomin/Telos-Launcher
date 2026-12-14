package de.mm20.launcher2.comms.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.json.JSONArray
import org.json.JSONObject

data class ScheduledSms(val id: Long, val number: String, val body: String, val atEpochMs: Long, val subId: Int = -1, val requireEncryption: Boolean = false)

object ScheduledSmsStore {
    private const val PREFS = "telos_scheduled_sms"
    private const val KEY = "items"
    private const val LAST_ID = "last_id"

    fun list(context: Context): List<ScheduledSms> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                scheduledSmsFromJson(o)
            }.sortedBy { it.atEpochMs }
        }.getOrDefault(emptyList()) // unreadable data must not crash the list
    }

    /** Alarms are gone after a restart: set them again. A message that is overdue goes out shortly. */
    @Synchronized
    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        list(context).forEach { schedule(context, it.copy(atEpochMs = maxOf(it.atEpochMs, now + 5_000))) }
    }

    @Synchronized
    fun add(context: Context, number: String, body: String, atEpochMs: Long, subId: Int = -1, requireEncryption: Boolean = false): ScheduledSms {
        val existing = list(context)
        val previousId = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(LAST_ID, 0L)
        val id = nextScheduledSmsId(System.currentTimeMillis(), previousId, existing.map { it.id }.toSet())
        val item = ScheduledSms(id, number, body, atEpochMs, subId, requireEncryption)
        persist(context, existing + item, lastId = id)
        schedule(context, item)
        return item
    }

    @Synchronized
    fun remove(context: Context, id: Long) {
        val items = list(context)
        items.firstOrNull { it.id == id }?.let { item -> cancelAlarms(context, item) }
        persist(context, items.filter { it.id != id })
    }

    /** Serializes cancellation with the send request and rejects stale or duplicate alarm deliveries. */
    @Synchronized
    internal fun dispatch(context: Context, alarm: ScheduledSms, send: (ScheduledSms) -> Boolean) {
        dispatchScheduledSms(alarm, list(context), send) { remove(context, it) }
    }

    private fun persist(context: Context, items: List<ScheduledSms>, lastId: Long? = null) {
        val arr = JSONArray()
        items.forEach {
            arr.put(scheduledSmsToJson(it))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString(KEY, arr.toString())
            if (lastId != null) putLong(LAST_ID, lastId)
        }.apply()
    }

    /** On Android 12 and later the user has to allow exact alarms (Settings, Alarms & reminders) */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }

    private fun schedule(context: Context, item: ScheduledSms) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, item)
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.atEpochMs, pi)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // without the "alarms and reminders" permission the system may delay it by minutes
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.atEpochMs, pi)
        } else {
            am.set(AlarmManager.RTC_WAKEUP, item.atEpochMs, pi)
        }
    }

    private fun alarmIntent(context: Context, item: ScheduledSms): Intent =
        Intent(context, ScheduledSmsReceiver::class.java).apply {
            data = Uri.Builder().scheme("telos-scheduled-sms").authority("alarm")
                .appendPath(item.id.toString()).build()
            putExtra("id", item.id)
            putExtra("number", item.number)
            putExtra("body", item.body)
            putExtra("sub", item.subId)
        }

    private fun requestCode(id: Long): Int = (id xor (id ushr 32)).toInt()

    private fun pending(context: Context, item: ScheduledSms): PendingIntent =
        PendingIntent.getBroadcast(context, requestCode(item.id), alarmIntent(context, item), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun cancelAlarms(context: Context, item: ScheduledSms) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        // Pre-upgrade alarms can collide. Ignore a canceled one when it fires rather than
        // cancelling a different legacy message that happens to share its request code.
        val intent = PendingIntent.getBroadcast(context, requestCode(item.id), alarmIntent(context, item), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        alarms.cancel(intent)
        intent.cancel()
    }

}

class ScheduledSmsReceiver : BroadcastReceiver(), KoinComponent {
    private val settings: CommsSettings by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val alarm = ScheduledSms(
            id = intent.getLongExtra("id", 0L),
            number = intent.getStringExtra("number").orEmpty(),
            body = intent.getStringExtra("body").orEmpty(),
            atEpochMs = 0L,
            subId = intent.getIntExtra("sub", -1),
        )
        val pending = goAsync()
        containedScope(Dispatchers.IO).launch {
            try {
                // If settings cannot be read, leave the item queued rather than risk a plaintext send.
                val enabled = settings.smsE2eEnabled.first()
                ScheduledSmsStore.dispatch(context, alarm) { item ->
                    val sims = SmsSims.active(context)
                    val subId = if (sims.isNotEmpty() && sims.none { it.subId == item.subId }) -1 else item.subId
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    val protect = mustEncryptScheduledSms(item, enabled, EncryptedSms.hasPeer(context, item.number))
                    if (!granted && protect) return@dispatch false
                    sendWithRequiredEncryption(
                        requireEncryption = protect,
                        encrypt = { EncryptedSms.encrypt(context, item.number, item.body) },
                        send = { wire ->
                            if (granted) SmsThreads.send(context, item.number, item.body, subId, wire)
                            else QuickSms.send(context, item.number, item.body)
                        },
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Sets the alarms of the scheduled messages again after a restart. */
class ScheduledSmsBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) ScheduledSmsStore.rescheduleAll(context)
    }
}
