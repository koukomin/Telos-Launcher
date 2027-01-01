package de.mm20.launcher2.ui.fit

/**
 * Public Mifflin–St Jeor BMR × activity (not OpenNutriTracker’s tables).
 * INVARIANT: activity factors are the common 1.2–1.9 PAL range.
 */
object FitEnergy {
    fun bmrKcal(weightKg: Float, heightCm: Float, age: Int, female: Boolean): Int {
        // Non-finite or implausible inputs must not surface as a precise-looking estimate.
        val weight = weightKg.takeIf { it.isFinite() }?.coerceIn(0f, 1000f) ?: 0f
        val height = heightCm.takeIf { it.isFinite() }?.coerceIn(0f, 300f) ?: 0f
        val base = 10f * weight + 6.25f * height - 5f * age.coerceIn(0, 150)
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

    fun toDisplay(kcal: Int, useKj: Boolean): Int = if (useKj) kotlin.math.round(kcal * 4.184).toInt() else kcal

    fun unitLabel(useKj: Boolean) = if (useKj) "kJ" else "kcal"

    fun streak(daysLogged: Set<String>, today: String): Int {
        if (today !in daysLogged) return 0
        // Strict ISO parsing: lenient date parsers roll invalid dates (e.g. Feb 30) forward.
        var day = runCatching { java.time.LocalDate.parse(today) }.getOrNull() ?: return 0
        if (day.toString() != today) return 0
        var n = 0
        while (day.toString() in daysLogged) {
            n++
            day = day.minusDays(1)
        }
        return n
    }

    fun weeksToWeight(currentKg: Float, targetKg: Float, dailyKcalDelta: Int): Int? {
        if (!currentKg.isFinite() || !targetKg.isFinite() || targetKg <= 0f ||
            kotlin.math.abs(currentKg - targetKg) < 0.2f) return null
        val weekly = dailyKcalDelta * 7
        if (weekly == 0) return null
        val need = (currentKg - targetKg) * 7700f
        val exact = need / weekly
        if (!exact.isFinite() || exact <= 0f) return null
        return kotlin.math.ceil(exact).toInt().coerceAtMost(520)
    }
}
