package de.mm20.launcher2.comms.sms

import org.json.JSONObject

/** A time-based ID remains unique after deletion and when the wall clock moves backwards. */
internal fun nextScheduledSmsId(now: Long, last: Long, used: Set<Long>): Long {
    var candidate = if (last in 0 until Long.MAX_VALUE) maxOf(now, last + 1, 1L) else 1L
    while (candidate in used) candidate = if (candidate == Long.MAX_VALUE) 1L else candidate + 1
    return candidate
}

/** The scheduled time may change during boot rescheduling; the message payload must still agree. */
internal fun scheduledSmsMatchesAlarm(stored: ScheduledSms, alarm: ScheduledSms): Boolean =
    stored.id == alarm.id && stored.number == alarm.number && stored.body == alarm.body && stored.subId == alarm.subId

/** INVARIANT: Dispatch only a still-scheduled matching payload while holding the cancellation lock. */
internal inline fun dispatchScheduledSms(
    alarm: ScheduledSms,
    scheduled: List<ScheduledSms>,
    send: (ScheduledSms) -> Boolean,
    remove: (Long) -> Unit,
) {
    val item = scheduled.firstOrNull { scheduledSmsMatchesAlarm(it, alarm) } ?: return
    if (send(item)) remove(item.id)
}

internal fun scheduledSmsFromJson(o: JSONObject): ScheduledSms =
    ScheduledSms(o.getLong("id"), o.getString("number"), o.getString("body"), o.getLong("at"),
        o.optInt("sub", -1), o.optBoolean("encrypt", false))

internal fun scheduledSmsToJson(item: ScheduledSms): JSONObject =
    JSONObject().put("id", item.id).put("number", item.number).put("body", item.body)
        .put("at", item.atEpochMs).put("sub", item.subId).put("encrypt", item.requireEncryption)

/** A protected schedule stays protected even if settings change before its alarm fires. */
internal fun mustEncryptScheduledSms(item: ScheduledSms, enabled: Boolean, hasPeer: Boolean): Boolean =
    item.requireEncryption || (enabled && hasPeer)
