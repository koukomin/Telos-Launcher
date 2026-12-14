package de.mm20.launcher2.ui.fit

import java.time.Instant
import java.time.ZoneId

/** Health totals use the same local calendar day as the diary and widget. */
internal fun fitLocalDayStart(now: Instant, zone: ZoneId): Instant =
    now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
