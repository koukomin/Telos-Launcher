package de.mm20.launcher2.ui.fit

/** Follow the calendar while viewing today; preserve an explicitly selected past day. */
internal fun fitDayAfterDateChange(selected: String, previousToday: String, today: String): String =
    if (selected == previousToday) today else selected
