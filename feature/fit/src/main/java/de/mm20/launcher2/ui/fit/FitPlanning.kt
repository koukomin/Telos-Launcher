package de.mm20.launcher2.ui.fit

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

internal data class FitMealTemplate(val id: String = UUID.randomUUID().toString(), val title: String, val meals: List<LoggedMeal>)
internal data class FitPlannedMeal(
    val id: String = UUID.randomUUID().toString(),
    val day: String,
    val title: String,
    val category: String,
    val meals: List<LoggedMeal>,
    val loggedIds: List<String> = emptyList(),
)

@Serializable
internal data class FitRoutineMove(val name: String, val sets: Int, val reps: Int, val kg: Double, val moveKey: String? = null)
@Serializable
internal data class FitRoutine(val id: String = UUID.randomUUID().toString(), val title: String, val moves: List<FitRoutineMove>)
@Serializable
internal data class FitTrainingSet(val name: String, val reps: Int, val kg: Double, val moveKey: String? = null)
@Serializable
internal data class FitTraining(val id: String, val title: String, val day: String, val sets: List<FitTrainingSet>, val routineId: String? = null)

internal object FitPlanningCodec {
    private val categories = setOf("breakfast", "lunch", "dinner", "snack")
    private val json = Json { ignoreUnknownKeys = true }
    fun validDate(day: String) = day.length == 10 && runCatching { LocalDate.parse(day).toString() == day }.getOrDefault(false)
    private fun validTitle(title: String) = title.isNotBlank() && title.length <= 160
    private fun validId(id: String) = id.isNotBlank() && id.length <= 300

    private fun validMoveKey(key: String?) = key == null || (key.isNotBlank() && key.length <= 64)

    fun validRoutine(routine: FitRoutine) = validId(routine.id) && validTitle(routine.title) &&
        routine.moves.size in 1..20 && routine.moves.all {
            validTitle(it.name) && it.sets in 1..10 && it.reps in 1..999 && it.kg.isFinite() &&
                it.kg in 0.0..2000.0 && validMoveKey(it.moveKey)
        }

    fun validTraining(workout: FitTraining) = validId(workout.id) && validTitle(workout.title) && validDate(workout.day) &&
        (workout.routineId == null || validId(workout.routineId)) && workout.sets.size in 1..200 && workout.sets.all {
            validTitle(it.name) && it.reps in 1..999 && it.kg.isFinite() && it.kg in 0.0..2000.0 &&
                validMoveKey(it.moveKey)
        }

    fun encodeRoutine(item: FitRoutine) = json.encodeToString(FitRoutine.serializer(), item)
    fun decodeRoutine(raw: String) = json.decodeFromString(FitRoutine.serializer(), raw).also { require(validRoutine(it)) }
    fun encodeTraining(item: FitTraining) = json.encodeToString(FitTraining.serializer(), item)
    fun decodeTraining(raw: String) = json.decodeFromString(FitTraining.serializer(), raw).also { require(validTraining(it)) }
    fun encodeTemplate(item: FitMealTemplate) = JSONObject().put("id", item.id).put("title", item.title)
        .put("meals", JSONArray(FitDiary.encodeMeals(item.meals))).toString()

    fun decodeTemplate(raw: String): FitMealTemplate {
        val row = JSONObject(raw)
        val template = FitMealTemplate(row.getString("id"), row.getString("title"), meals(row))
        require(validId(template.id) && validTitle(template.title))
        return template
    }

    fun encodePlan(item: FitPlannedMeal) = JSONObject().put("id", item.id).put("day", item.day)
        .put("title", item.title).put("category", item.category)
        .put("meals", JSONArray(FitDiary.encodeMeals(item.meals))).put("loggedIds", JSONArray(item.loggedIds)).toString()

    fun decodePlan(raw: String): FitPlannedMeal {
        val row = JSONObject(raw)
        val links = row.optJSONArray("loggedIds")
        require((links?.length() ?: 0) <= 100)
        val loggedIds = (0 until (links?.length() ?: 0)).map { links!!.getString(it) }
        val plan = FitPlannedMeal(row.getString("id"), row.getString("day"), row.getString("title"),
            row.getString("category"), meals(row), loggedIds)
        require(validId(plan.id) && validTitle(plan.title) && validDate(plan.day) && plan.category in categories)
        require(loggedIds.isEmpty() || (loggedIds.size == plan.meals.size &&
            loggedIds.distinct().size == loggedIds.size && loggedIds.all(::validId)))
        return plan
    }

    private fun meals(row: JSONObject): List<LoggedMeal> {
        val array = row.getJSONArray("meals")
        require(array.length() in 1..100)
        val values = FitDiary.decodeMeals(array.toString())
        require(values.size == array.length() && values.all { validId(it.id) && it.name.isNotBlank() && it.name.length <= 600 })
        return values
    }

    fun previousSets(workouts: List<FitTraining>, movement: String, moveKey: String? = null): List<FitTrainingSet> {
        val target = movement.trim().lowercase(Locale.ROOT)
        // Do not depend on caller ordering: the most recent day wins.
        return workouts.sortedByDescending { it.day }.firstNotNullOfOrNull { workout ->
            workout.sets.filter { if (moveKey != null) it.moveKey == moveKey else it.name.trim().lowercase(Locale.ROOT) == target }.takeIf { it.isNotEmpty() }
        }.orEmpty()
    }
}
