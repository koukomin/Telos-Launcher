package de.mm20.launcher2.appmanagement.privacy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.getSystemService
import de.mm20.launcher2.base.containedScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class PrivacyEventType {
    Camera, Microphone, Location, Clipboard, BlockedNetwork, ScreenOffAccess
}

data class PrivacyTimelineEvent(
    val id: String,
    val packageName: String,
    val eventType: PrivacyEventType,
    val timestampMs: Long = System.currentTimeMillis(),
    val isScreenOff: Boolean = false,
    val details: String = "",
    // Null means the producer did not observe a complete start/end interval.
    val durationMs: Long? = null,
) {
    init { require(durationMs == null || durationMs >= 0) }
}

class PrivacyTimelineRepository(private val context: Context) {
    private val _events = MutableStateFlow<List<PrivacyTimelineEvent>>(java.util.Collections.emptyList())
    val events: StateFlow<List<PrivacyTimelineEvent>> = _events.asStateFlow()

    @kotlin.jvm.Volatile
    private var screenInteractive = true

    init {
        val powerManager = context.getSystemService<PowerManager>()
        screenInteractive = powerManager?.isInteractive != false

        val filter = IntentFilter()
        filter.addAction(Intent.ACTION_SCREEN_ON)
        filter.addAction(Intent.ACTION_SCREEN_OFF)

        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> screenInteractive = true
                    Intent.ACTION_SCREEN_OFF -> screenInteractive = false
                }
            }
        }, filter)
    }

    fun recordEvent(
        packageName: String,
        eventType: PrivacyEventType,
        details: String = "",
        durationMs: Long? = null,
    ) {
        require(durationMs == null || durationMs >= 0)
        if (packageName.length == 0) return
        containedScope(Dispatchers.IO).launch {
            val event = PrivacyTimelineEvent(
                id = UUID.randomUUID().toString(),
                packageName = packageName,
                eventType = eventType,
                timestampMs = System.currentTimeMillis(),
                isScreenOff = !screenInteractive,
                details = details,
                durationMs = durationMs,
            )
            withContext(Dispatchers.Default) {
                val current = java.util.ArrayList(_events.value)
                current.add(event)
                if (current.size > 500) {
                    _events.value = current.subList(current.size - 500, current.size)
                } else {
                    _events.value = current
                }
            }
        }
    }

    fun pruneOldEvents(maxAgeMs: Long = 7 * 86_400_000L) {
        containedScope(Dispatchers.IO).launch {
            withContext(Dispatchers.Default) {
                val cutoff = System.currentTimeMillis() - maxAgeMs
                val filtered = java.util.ArrayList<PrivacyTimelineEvent>()
                for (ev in _events.value) {
                    if (ev.timestampMs > cutoff) filtered.add(ev)
                }
                _events.value = filtered
            }
        }
    }
}
