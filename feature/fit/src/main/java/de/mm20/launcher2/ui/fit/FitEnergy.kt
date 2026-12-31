package de.mm20.launcher2.ui.fit

/**
 * Public Mifflin–St Jeor BMR × activity (not OpenNutriTracker’s tables).
 * INVARIANT: activity factors are the common 1.2–1.9 PAL range.
 */
object FitEnergy {
    fun bmrKcal(weightKg: Float, heightCm: Float, age: Int, female: Boolean): Int {
        val base = 10f * weightKg + 6.25f * heightCm - 5f * age
        return (if (female) base - 161f else base + 5f).toInt().coerceIn(800, 5000)
    }

    fun pal(activity: String): Float = when (activity) {
        "sedentary" -> 1.2f
        "light" -> 1.375f
        "active" -> 1.725f
        "very" -> 1.9f
        "extra" -> 1.9f
        else -> 1.55f
    }

    fun suggestedKcal(weightKg: Float, heightCm: Float, age: Int, female: Boolean, activity: String): Int =
        (bmrKcal(weightKg, heightCm, age, female) * pal(activity)).toInt().coerceIn(1200, 4500)

    fun toDisplay(kcal: Int, useKj: Boolean): Int = if (useKj) (kcal * 4.184f).toInt() else kcal

    fun unitLabel(useKj: Boolean) = if (useKj) "kJ" else "kcal"

    fun streak(daysLogged: Set<String>, today: String): Int {
        if (today !in daysLogged) return 0
        var n = 0
        val cal = java.util.Calendar.getInstance()
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        cal.time = fmt.parse(today) ?: return 0
        while (fmt.format(cal.time) in daysLogged) {
            n++
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        }
        return n
    }

    fun weeksToWeight(currentKg: Float, targetKg: Float, dailyKcalDelta: Int): Int? {
        if (targetKg <= 0f || kotlin.math.abs(currentKg - targetKg) < 0.2f) return null
        val weekly = dailyKcalDelta * 7
        if (weekly == 0) return null
        val need = (currentKg - targetKg) * 7700f
        val weeks = (need / weekly).toInt()
        return if (weeks <= 0) null else weeks.coerceAtMost(520)
    }
}
