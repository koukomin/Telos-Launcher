package de.mm20.launcher2.data.comms

import de.mm20.launcher2.comms.repository.CallHistoryWindow
import java.util.Calendar
import java.util.TimeZone

internal data class CallHistorySelection(val where: String, val arguments: List<String>)

internal fun checkedCallLogDeleteCount(count: Int): Int {
    check(count >= 0) { "Call log provider did not complete deletion" }
    return count
}

/** Exclude calls dated after confirmation from the deletion. */
internal fun callHistorySelection(
    window: CallHistoryWindow,
    confirmedAtMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
): CallHistorySelection {
    if (window == CallHistoryWindow.All) {
        return CallHistorySelection("date <= ?", listOf(confirmedAtMillis.toString()))
    }
    val start = Calendar.getInstance(timeZone).apply {
        timeInMillis = confirmedAtMillis
        when (window) {
            CallHistoryWindow.Hour -> add(Calendar.HOUR_OF_DAY, -1)
            CallHistoryWindow.Day -> add(Calendar.DAY_OF_YEAR, -1)
            CallHistoryWindow.Week -> add(Calendar.DAY_OF_YEAR, -7)
            CallHistoryWindow.Month -> add(Calendar.MONTH, -1)
            CallHistoryWindow.All -> error("All has no date range")
        }
    }.timeInMillis
    require(start <= confirmedAtMillis)
    return CallHistorySelection("date >= ? AND date <= ?", listOf(start.toString(), confirmedAtMillis.toString()))
}
