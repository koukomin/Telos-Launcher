package de.mm20.launcher2.ui.fit

import android.content.Context
import org.json.JSONObject

/** Public Daily Dozen food-group serving targets (Dr. Greger / NutritionFacts.org). Not their app UI. */
data class DozenItem(val id: String, val target: Int)

object FitDozen {
    val items = listOf(
        DozenItem("beans", 3),
        DozenItem("berries", 1),
        DozenItem("fruits", 3),
        DozenItem("cruciferous", 1),
        DozenItem("greens", 2),
        DozenItem("vegetables", 2),
        DozenItem("flax", 1),
        DozenItem("nuts", 1),
        DozenItem("spices", 1),
        DozenItem("grains", 3),
        DozenItem("beverages", 5),
        DozenItem("exercise", 1),
    )

    fun load(context: Context, day: String): Map<String, Int> {
        val raw = FitDiary.prefs(context).getString("dozen_$day", "{}") ?: "{}"
        val o = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        return items.associate { it.id to o.optInt(it.id).coerceIn(0, it.target) }
    }

    fun save(context: Context, day: String, counts: Map<String, Int>) {
        val o = JSONObject()
        counts.forEach { (k, v) -> o.put(k, v) }
        FitDiary.prefs(context).edit().putString("dozen_$day", o.toString()).apply()
    }

    fun bump(counts: Map<String, Int>, id: String, delta: Int): Map<String, Int> {
        val target = items.firstOrNull { it.id == id }?.target ?: return counts
        val next = ((counts[id] ?: 0) + delta).coerceIn(0, target)
        return counts + (id to next)
    }

    fun filled(counts: Map<String, Int>): Int =
        items.count { (counts[it.id] ?: 0) >= it.target }
}
