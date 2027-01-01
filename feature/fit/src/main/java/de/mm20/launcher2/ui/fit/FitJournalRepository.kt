package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthSharing
import de.mm20.launcher2.services.health.FitShareEvent
import de.mm20.launcher2.services.health.FitShareIssue
import de.mm20.launcher2.services.health.FitShareQueue
import de.mm20.launcher2.services.health.FitShareStatus
import de.mm20.launcher2.services.health.FitSharedExercise

import android.content.Context
import android.content.SharedPreferences
import androidx.room.withTransaction
import de.mm20.launcher2.database.fit.FitJournalDatabase
import de.mm20.launcher2.database.fit.FitJournalRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

internal data class FitUndo(
    val before: LoggedMeal?,
    val after: LoggedMeal?,
    val added: List<LoggedMeal> = emptyList(),
    val planId: String? = null,
)

class FitJournalRepository internal constructor(
    private val db: FitJournalDatabase,
    private val legacy: SharedPreferences,
    private val routes: FitRouteStore? = null,
) : FitShareQueue {
    override val workerClass get() = FitHealthShareWorker::class.java
    private val dao get() = db.journal()

    suspend fun prepare() = withContext(Dispatchers.IO) {
        if (dao.find("meta", "legacy_import") != null) return@withContext
        db.withTransaction {
            // INVARIANT: The marker and imported meals, saved foods and recipes commit together.
            if (dao.find("meta", "legacy_import") != null) return@withTransaction
            fun payload(key: String) = legacy.getString(key, null) ?: "[]"
            val meals = payload("meals")
            val library = payload("library")
            val recipes = payload("recipes")
            val exercises = payload("exercises")
            fun imported(raw: String, entries: List<FitJournalRow>): List<FitJournalRow> {
                check(JSONArray(raw).length() == entries.size) { "Fit legacy data could not be read" }
                val ids = hashSetOf<String>()
                return entries.map { row ->
                    if (ids.add(row.id)) row else {
                        val id = UUID.randomUUID().toString()
                        ids.add(id)
                        when (row.kind) {
                            RECIPE -> recipeRow(FitDiary.decodeRecipes(row.payload).single().copy(id = id))
                            EXERCISE -> exerciseRow(decodeExercise(row).copy(id = id))
                            else -> mealRow(decodeMeal(row).copy(id = id), row.kind)
                        }
                    }
                }
            }
            val rows = imported(meals, FitDiary.decodeMeals(meals).map { mealRow(it) }) +
                imported(library, FitDiary.decodeMeals(library).asReversed().map { mealRow(it, LIBRARY) }) +
                imported(recipes, FitDiary.decodeRecipes(recipes).map(::recipeRow)) +
                imported(exercises, FitDiary.decodeExercises(exercises).map(::exerciseRow))
            // Execute in bounded batches within the same transaction.
            rows.chunked(200).forEach { dao.put(*it.toTypedArray()) }
            dao.put(FitJournalRow("meta", "legacy_import", "", 0, ""))
        }
    }

    fun observeDay(day: String) = flow {
        prepare()
        emitAll(dao.observeDay(MEAL, day).map { rows -> rows.mapNotNull(::decodeMealOrNull) })
    }.flowOn(Dispatchers.IO)

    fun observeExercise(day: String) = flow {
        prepare()
        emitAll(dao.observeDay(EXERCISE, day).map { rows -> rows.mapNotNull(::decodeExerciseOrNull) })
    }.flowOn(Dispatchers.IO)

    fun observeExerciseRange(start: String, end: String) = flow {
        prepare()
        emitAll(dao.observeKindRange(EXERCISE, start, end).map { rows -> rows.mapNotNull(::decodeExerciseOrNull) })
    }.flowOn(Dispatchers.IO)

    suspend fun saveExercise(item: LoggedExercise) = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            dao.put(exerciseRow(item))
            enqueue(EXERCISE_OUT, item.id, item.day, FitDiary.encodeExercises(listOf(item)))
        }
    }

    suspend fun removeExercise(id: String) = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val before = dao.find(EXERCISE, id) ?: return@withTransaction
            dao.remove(EXERCISE, id)
            dao.remove(TRAINING, id)
            dao.remove(GPS, id)
            enqueue(EXERCISE_OUT, id, before.day, null)
        }
        routes?.delete(id)
    }

    internal fun observeGpsRange(start: String, end: String) = flow {
        prepare()
        emitAll(dao.observeKindRange(GPS, start, end).map { rows ->
            rows.mapNotNull { row ->
                runCatching { FitGpsTrack.decode(row.payload) }.getOrNull()
            }.associateBy { it.id }
        })
    }.flowOn(Dispatchers.IO)

    internal fun observeGpsRoute(id: String) = dao.observeEntry(GPS, id).map { row ->
        row?.let { runCatching { FitGpsTrack.decode(it.payload) }.getOrNull() }?.let { track ->
            track.copy(points = if (track.hasRoute) routes?.read(id).orEmpty() else emptyList())
        }
    }.flowOn(Dispatchers.IO)

    internal suspend fun saveGps(item: LoggedExercise, track: FitGpsTrack) = withContext(Dispatchers.IO) {
        require(track.id == item.id && item.kind == track.kind && track.kind in FitGpsMath.kinds)
        require(track.points.size <= FitGpsMath.MaxPoints && track.laps.size <= 200)
        prepare()
        val hasRoute = track.points.isNotEmpty()
        if (hasRoute) requireNotNull(routes).save(track.id, track.points)
        db.withTransaction {
            val metadata = track.copy(points = emptyList(), hasRoute = hasRoute)
            dao.put(exerciseRow(item), FitJournalRow(GPS, track.id, item.day, 0, FitGpsTrack.encode(metadata)))
            // Only the exercise summary is eligible for sharing. Coordinates never enter this database.
            enqueue(EXERCISE_OUT, item.id, item.day, FitDiary.encodeExercises(listOf(item)))
        }
    }

    suspend fun deleteGpsRoute(id: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val row = dao.find(GPS, id) ?: return@withTransaction
            val track = FitGpsTrack.decode(row.payload)
            routes?.delete(id)
            dao.put(row.copy(payload = FitGpsTrack.encode(track.copy(points = emptyList(), hasRoute = false))))
        }
    }

    suspend fun exercisesForExport() = withContext(Dispatchers.IO) {
        prepare()
        dao.all(EXERCISE).asReversed().map(::decodeExercise)
    }

    private suspend fun prepareWater() = withContext(Dispatchers.IO) {
        if (dao.find(META, WATER_IMPORT) != null) return@withContext
        db.withTransaction {
            if (dao.find(META, WATER_IMPORT) != null) return@withTransaction
            val days = legacy.all.mapNotNull { (key, value) ->
                val day = key.takeIf { it.startsWith("water_") }?.removePrefix("water_") ?: return@mapNotNull null
                val amount = (value as? Int)?.takeIf { it >= 0 } ?: return@mapNotNull null
                if (runCatching { LocalDate.parse(day).toString() == day }.getOrDefault(false)) {
                    FitJournalRow(WATER, day, day, 0, amount.coerceAtMost(100_000).toString())
                } else null
            }
            days.chunked(200).forEach { dao.put(*it.toTypedArray()) }
            dao.put(FitJournalRow(META, WATER_IMPORT, "", 0, ""))
        }
    }

    fun observeWater(day: String) = flow {
        prepareWater()
        emitAll(dao.observeEntry(WATER, day).map { it?.payload?.toIntOrNull() ?: 0 })
    }.flowOn(Dispatchers.IO)

    suspend fun changeWater(day: String, delta: Int?, nowMillis: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            prepareWater()
            db.withTransaction {
                val previous = dao.find(WATER, day)?.payload?.toIntOrNull() ?: 0
                val amount = if (delta == null) 0 else (previous.toLong() + delta).coerceIn(0L, 100_000L).toInt()
                if (amount != previous) {
                    dao.put(FitJournalRow(WATER, day, day, 0, amount.toString()))
                    enqueue(WATER_OUT, day, day, amount.takeIf { it > 0 }?.toString(), nowMillis)
                }
                amount
            }
        }

    override suspend fun sharingEnabled(): Boolean = withContext(Dispatchers.IO) {
        dao.find(META, SHARING)?.payload == "true"
    }

    fun observeSharing() = dao.observeEntry(META, SHARING).map { it?.payload == "true" }

    fun observeShareStatus() = combine(
        dao.observePendingCount(),
        dao.observeEntry(META, SHARE_LAST_SENT),
        dao.observeEntry(META, SHARE_ISSUE),
        FitHealthSharing.sending,
    ) { count, last, issue, sending ->
        FitShareStatus(count, last?.payload?.toLongOrNull(),
            FitShareIssue.entries.firstOrNull { it.name == issue?.payload }.takeIf { count > 0 }, sending)
    }

    override suspend fun saveShareIssue(issue: FitShareIssue?) = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (issue == null) dao.remove(META, SHARE_ISSUE)
            else if (dao.find(META, SHARING)?.payload == "true") {
                dao.put(FitJournalRow(META, SHARE_ISSUE, "", 0, issue.name))
            }
        }
    }

    override fun decodeSharedExercise(entry: String): FitSharedExercise =
        FitDiary.decodeExercises(entry).single().let {
            FitSharedExercise(it.id, it.name, it.minutes, it.day, it.kind, it.endedAt)
        }

    suspend fun setSharing(enabled: Boolean) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.put(FitJournalRow(META, SHARING, "", 0, enabled.toString()))
            if (!enabled) {
                dao.clearOutbound()
                dao.remove(META, SHARE_ISSUE)
            }
        }
    }

    override suspend fun pendingShares() = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (dao.find(META, SHARING)?.payload != "true") return@withTransaction emptyList()
            (dao.all(WATER_OUT) + dao.all(EXERCISE_OUT)).map { row ->
                val data = JSONObject(row.payload)
                FitShareEvent(row.kind, row.id, row.day, data.getLong("version"), data.getLong("createdAt"),
                    data.optString("entry").takeIf(String::isNotEmpty))
            }.sortedBy { it.version }
        }
    }

    override suspend fun isCurrentShare(event: FitShareEvent) = withContext(Dispatchers.IO) {
        dao.find(event.kind, event.id)?.let { JSONObject(it.payload).optLong("version") == event.version } == true
    }

    override suspend fun acknowledgeShare(event: FitShareEvent) = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (isCurrentShare(event)) {
                dao.remove(event.kind, event.id)
                dao.put(FitJournalRow(META, SHARE_LAST_SENT, "", 0, System.currentTimeMillis().toString()))
            }
        }
    }

    // INVARIANT: Changes to a shared entry and the corresponding outbox item are atomic.
    // The counter survives acknowledgements and disabling sharing, so retries cannot resurrect older versions.
    private suspend fun enqueue(kind: String, id: String, day: String, entry: String?, now: Long = System.currentTimeMillis()) {
        if (dao.find(META, SHARING)?.payload != "true") return
        val last = dao.find(META, SHARE_VERSION)?.payload?.toLongOrNull() ?: 0L
        val version = maxOf(now, last + 1)
        dao.put(
            FitJournalRow(META, SHARE_VERSION, "", 0, version.toString()),
            FitJournalRow(kind, id, day, 0, JSONObject().put("version", version).put("createdAt", now).put("entry", entry).toString()),
        )
    }

    fun observeDays() = flow {
        prepare()
        emitAll(dao.observeDays().map { rows -> rows.associate { it.day to it.calories } })
    }.flowOn(Dispatchers.IO)

    fun observeRecents() = flow {
        prepare()
        emitAll(dao.observeRecent(MEAL, 60).map { rows -> FitFoodDiary.recents(rows.asReversed().mapNotNull(::decodeMealOrNull)) })
    }.flowOn(Dispatchers.IO)

    /** Most frequently logged foods, from a bounded recent window. */
    fun observeFrequent() = flow {
        prepare()
        emitAll(dao.observeRecent(MEAL, 300).map { rows -> FitFoodDiary.frequent(rows.asReversed().mapNotNull(::decodeMealOrNull)) })
    }.flowOn(Dispatchers.IO)

    fun observeLibrary() = flow {
        prepare()
        emitAll(dao.observeRecent(LIBRARY, 200).map { rows -> rows.mapNotNull(::decodeMealOrNull) })
    }.flowOn(Dispatchers.IO)

    fun observeRecipes() = flow {
        prepare()
        emitAll(dao.observeRecent(RECIPE, Int.MAX_VALUE).map { rows -> rows.mapNotNull { runCatching { FitDiary.decodeRecipes(it.payload).single() }.getOrNull() } })
    }.flowOn(Dispatchers.IO)

    fun observePersonalFoods() = flow {
        prepare()
        emitAll(dao.observeRecent(PERSONAL, Int.MAX_VALUE).map { rows -> rows.mapNotNull(::decodeMealOrNull) })
    }.flowOn(Dispatchers.IO)

    suspend fun savePersonalFood(food: LoggedMeal) = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val barcode = food.catalogId
            if (barcode != null && dao.all(PERSONAL).any { it.id != food.id && decodeMeal(it).catalogId == barcode }) {
                throw FitDuplicateBarcode()
            }
            dao.put(mealRow(food, PERSONAL))
        }
    }

    suspend fun removePersonalFood(id: String) = withContext(Dispatchers.IO) {
        prepare()
        dao.remove(PERSONAL, id)
    }

    fun observeMealRange(start: String, end: String) = flow {
        prepare()
        emitAll(dao.observeMealRange(start, end).map { rows -> rows.mapNotNull(::decodeMealOrNull).groupBy { it.day } })
    }.flowOn(Dispatchers.IO)

    internal fun observeTemplates() = flow {
        prepare()
        emitAll(dao.observeRecent(TEMPLATE, Int.MAX_VALUE).map { rows -> rows.mapNotNull { runCatching { FitPlanningCodec.decodeTemplate(it.payload) }.getOrNull() } })
    }.flowOn(Dispatchers.IO)

    internal fun observePlans(start: String, end: String) = flow {
        prepare()
        emitAll(dao.observeKindRange(PLAN, start, end).map { rows -> rows.mapNotNull { runCatching { FitPlanningCodec.decodePlan(it.payload) }.getOrNull() } })
    }.flowOn(Dispatchers.IO)

    internal suspend fun saveTemplate(template: FitMealTemplate) = withContext(Dispatchers.IO) {
        prepare()
        val row = templateRow(template)
        FitPlanningCodec.decodeTemplate(row.payload)
        dao.put(row)
    }

    suspend fun removeTemplate(id: String) = withContext(Dispatchers.IO) {
        prepare()
        dao.remove(TEMPLATE, id)
    }

    internal suspend fun savePlan(plan: FitPlannedMeal) = withContext(Dispatchers.IO) {
        prepare()
        val row = planRow(plan)
        FitPlanningCodec.decodePlan(row.payload)
        dao.put(row)
    }

    /** Batch insert for copied days/weeks: validated first, written together. */
    internal suspend fun savePlans(plans: List<FitPlannedMeal>) = withContext(Dispatchers.IO) {
        if (plans.isEmpty()) return@withContext
        prepare()
        val rows = plans.map { planRow(it) }
        rows.forEach { FitPlanningCodec.decodePlan(it.payload) }
        dao.put(*rows.toTypedArray())
    }

    suspend fun removePlan(id: String) = withContext(Dispatchers.IO) {
        prepare()
        dao.remove(PLAN, id)
    }

    // INVARIANT: A plan never affects totals until explicitly logged. The linked diary rows
    // and the consumed marker are written together so repeated taps cannot log it twice.
    internal suspend fun logPlan(id: String, today: String = FitDiary.today()): FitUndo? = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val plan = dao.find(PLAN, id)?.let { FitPlanningCodec.decodePlan(it.payload) } ?: return@withTransaction null
            if (plan.loggedIds.isNotEmpty() || plan.day > today) return@withTransaction null
            val meals = plan.meals.map {
                it.copy(id = UUID.randomUUID().toString(), category = plan.category, day = plan.day)
            }
            dao.put(*meals.map { mealRow(it) }.toTypedArray(),
                planRow(plan.copy(loggedIds = meals.map { it.id })))
            FitUndo(null, null, meals, plan.id)
        }
    }

    internal fun observeRoutines() = flow {
        prepare()
        emitAll(dao.observeRecent(ROUTINE, Int.MAX_VALUE).map { rows -> rows.map { FitPlanningCodec.decodeRoutine(it.payload) } })
    }.flowOn(Dispatchers.IO)

    internal fun observeTraining() = flow {
        prepare()
        emitAll(dao.observeRecent(TRAINING, 80).map { rows -> rows.map { FitPlanningCodec.decodeTraining(it.payload) }.sortedByDescending { it.day } })
    }.flowOn(Dispatchers.IO)

    internal suspend fun saveRoutine(routine: FitRoutine) = withContext(Dispatchers.IO) {
        require(FitPlanningCodec.validRoutine(routine))
        prepare()
        dao.put(routineRow(routine))
    }

    suspend fun removeRoutine(id: String) = withContext(Dispatchers.IO) {
        prepare()
        dao.remove(ROUTINE, id)
    }

    internal suspend fun saveTraining(workout: FitTraining, minutes: Int, endedAt: Long) = withContext(Dispatchers.IO) {
        require(FitPlanningCodec.validTraining(workout) && minutes in 1..1440)
        prepare()
        db.withTransaction {
            val summary = LoggedExercise(workout.id, workout.title, minutes, 0, workout.day, "weights", endedAt)
            dao.put(exerciseRow(summary), trainingRow(workout))
            enqueue(EXERCISE_OUT, summary.id, summary.day, FitDiary.encodeExercises(listOf(summary)))
        }
    }

    internal suspend fun backupSnapshot(): FitBackup = withContext(Dispatchers.IO) {
        prepare()
        prepareWater()
        db.withTransaction {
            FitBackup(
                meals = dao.all(MEAL).asReversed().map(::decodeMeal),
                exercises = dao.all(EXERCISE).asReversed().map(::decodeExercise),
                saved = dao.all(LIBRARY).asReversed().map(::decodeMeal),
                foods = dao.all(PERSONAL).asReversed().map(::decodeMeal),
                recipes = dao.all(RECIPE).asReversed().map { FitDiary.decodeRecipes(it.payload).single() },
                water = dao.all(WATER).associate { it.day to it.payload.toInt() },
                templates = dao.all(TEMPLATE).asReversed().map { FitPlanningCodec.decodeTemplate(it.payload) },
                plans = dao.all(PLAN).asReversed().map { FitPlanningCodec.decodePlan(it.payload) },
                routines = dao.all(ROUTINE).asReversed().map { FitPlanningCodec.decodeRoutine(it.payload) },
                training = dao.all(TRAINING).asReversed().map { FitPlanningCodec.decodeTraining(it.payload) },
            )
        }
    }

    // INVARIANT: A Fit backup only inserts. Existing records and barcode overrides win.
    internal suspend fun restoreBackup(backup: FitBackup, apply: Boolean): FitRestoreCount = withContext(Dispatchers.IO) {
        prepare()
        prepareWater()
        db.withTransaction {
            val barcodes = dao.all(PERSONAL).mapNotNullTo(mutableSetOf()) { decodeMeal(it).catalogId }
            val knownMealIds = dao.ids(MEAL).toSet() + backup.meals.map { it.id }
            val batches = listOf(
                MEAL to backup.meals.map { mealRow(it) },
                EXERCISE to backup.exercises.map(::exerciseRow),
                LIBRARY to backup.saved.map { mealRow(it, LIBRARY) },
                PERSONAL to backup.foods.map { mealRow(it, PERSONAL) },
                RECIPE to backup.recipes.map(::recipeRow),
                TEMPLATE to backup.templates.map(::templateRow),
                // A restored plan whose logged diary rows are not in this backup
                // (or already present) must be loggable again, not stuck "eaten".
                PLAN to backup.plans.map { plan ->
                    planRow(if (plan.loggedIds.all { it in knownMealIds }) plan else plan.copy(loggedIds = emptyList()))
                },
                ROUTINE to backup.routines.map(::routineRow),
                TRAINING to backup.training.map(::trainingRow),
                WATER to backup.water.map { (day, ml) -> FitJournalRow(WATER, day, day, 0, ml.toString()) },
            )
            var added = 0
            var skipped = 0
            for ((kind, rows) in batches) {
                val ids = dao.ids(kind).toMutableSet()
                val fresh = rows.filter { row ->
                    row.id !in ids && (kind != PERSONAL || decodeMeal(row).catalogId?.let(barcodes::add) != false) &&
                        ids.add(row.id)
                }
                if (apply) fresh.chunked(200).forEach { dao.put(*it.toTypedArray()) }
                added += fresh.size
                skipped += rows.size - fresh.size
            }
            FitRestoreCount(added, skipped)
        }
    }

    /** Log a widget meal without exposing the feature-internal undo record. */
    suspend fun addWidgetMeal(meal: LoggedMeal) {
        add(meal, rememberFood = false)
    }

    internal suspend fun add(meal: LoggedMeal, rememberFood: Boolean): FitUndo = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            dao.put(mealRow(meal))
            if (rememberFood) saveLibraryMeal(meal, favoriteToggle = false)
            FitUndo(null, meal)
        }
    }

    internal suspend fun edit(meal: LoggedMeal): FitUndo? = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val before = dao.find(MEAL, meal.id)?.let(::decodeMeal) ?: return@withTransaction null
            dao.put(mealRow(meal))
            FitUndo(before, meal)
        }
    }

    internal suspend fun remove(id: String): FitUndo? = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val before = dao.find(MEAL, id)?.let(::decodeMeal) ?: return@withTransaction null
            dao.remove(MEAL, id)
            FitUndo(before, null)
        }
    }

    internal suspend fun undo(action: FitUndo) = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            if (action.added.isNotEmpty()) {
                if (action.planId != null) {
                    val plan = dao.find(PLAN, action.planId)?.let { FitPlanningCodec.decodePlan(it.payload) }
                    if (plan != null) {
                        if (plan.loggedIds != action.added.map { it.id } ||
                            action.added.any { meal -> dao.find(MEAL, meal.id)?.let(::decodeMeal) != meal }) return@withTransaction
                        dao.put(planRow(plan.copy(loggedIds = emptyList())))
                    }
                    // Plan already deleted: still undo the diary rows it added.
                }
                action.added.forEach { meal ->
                    if (dao.find(MEAL, meal.id)?.let(::decodeMeal) == meal) dao.remove(MEAL, meal.id)
                }
                return@withTransaction
            }
            val id = action.after?.id ?: action.before?.id ?: return@withTransaction
            val current = dao.find(MEAL, id)?.let(::decodeMeal)
            // A notification must never undo a newer edit by another screen.
            if (current != action.after) return@withTransaction
            if (action.before == null) dao.remove(MEAL, id) else dao.put(mealRow(action.before))
        }
    }

    suspend fun favorite(meal: LoggedMeal) = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction { saveLibraryMeal(meal, favoriteToggle = true) }
    }

    private suspend fun saveLibraryMeal(meal: LoggedMeal, favoriteToggle: Boolean) {
        val key = "${meal.isSupplement}:${meal.catalogId ?: meal.name.lowercase(Locale.ROOT)}"
        val before = dao.find(LIBRARY, key)?.let(::decodeMeal) ?: dao.all(LIBRARY).map(::decodeMeal).firstOrNull {
            it.isSupplement == meal.isSupplement && if (meal.catalogId != null) it.catalogId == meal.catalogId
            else it.catalogId == null && it.name.equals(meal.name, ignoreCase = true)
        }
        if (before != null) dao.remove(LIBRARY, before.id)
        dao.put(mealRow(meal.copy(id = key, favorite = if (favoriteToggle) before?.favorite != true else before?.favorite == true), LIBRARY))
        dao.all(LIBRARY).drop(200).forEach { dao.remove(LIBRARY, it.id) }
    }

    suspend fun saveRecipe(recipe: SavedRecipe) = withContext(Dispatchers.IO) {
        prepare()
        dao.put(recipeRow(recipe))
    }

    internal suspend fun addLegacyRecipe(recipe: SavedRecipe, day: String): FitUndo = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val copies = recipe.items.map { it.copy(id = UUID.randomUUID().toString(), day = day) }
            dao.put(*copies.map { mealRow(it) }.toTypedArray())
            FitUndo(null, null, copies)
        }
    }

    /**
     * Copy one meal section (e.g. yesterday's breakfast) onto [to], optionally
     * into a different section. Supplements are never copied this way.
     */
    internal suspend fun copyMeal(
        from: String,
        to: String,
        fromCategory: String,
        toCategory: String = fromCategory,
    ): FitUndo? = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val source = dao.day(from).mapNotNull(::decodeMealOrNull)
            val copies = FitFoodDiary.copyMealCopies(source, fromCategory, to, toCategory)
            if (copies.isEmpty()) return@withTransaction null
            dao.put(*copies.map { mealRow(it) }.toTypedArray())
            FitUndo(null, null, copies)
        }
    }

    internal suspend fun copyDay(from: String, to: String): FitUndo? = withContext(Dispatchers.IO) {
        prepare()
        db.withTransaction {
            val copies = dao.day(from).map { decodeMeal(it).copy(id = UUID.randomUUID().toString(), day = to) }
            if (copies.isEmpty()) return@withTransaction null
            dao.put(*copies.map { mealRow(it) }.toTypedArray())
            FitUndo(null, null, copies)
        }
    }

    suspend fun mealsForExport() = withContext(Dispatchers.IO) {
        prepare()
        dao.all(MEAL).asReversed().map(::decodeMeal)
    }

    companion object {
        const val WATER_OUT = FitShareEvent.WATER_OUT
        const val EXERCISE_OUT = FitShareEvent.EXERCISE_OUT
        private const val META = "meta"
        private const val WATER = "water"
        private const val WATER_IMPORT = "water_import"
        private const val SHARING = "health_sharing"
        private const val SHARE_LAST_SENT = "health_last_sent"
        private const val SHARE_ISSUE = "health_send_issue"
        private const val SHARE_VERSION = "health_version"
        private const val MEAL = "meal"
        private const val TEMPLATE = "meal_template"
        private const val PLAN = "meal_plan"
        private const val ROUTINE = "workout_routine"
        private const val GPS = "exercise_gps"
        private const val TRAINING = "workout_training"
        private const val LIBRARY = "library"
        private const val PERSONAL = "personal"
        private const val RECIPE = "recipe"
        private const val EXERCISE = "exercise"

        fun get(context: Context) = FitJournalRepository(FitJournalDatabase.get(context), FitDiary.prefs(context), FitRouteStore(context))
        private fun templateRow(item: FitMealTemplate) =
            FitJournalRow(TEMPLATE, item.id, "", 0, FitPlanningCodec.encodeTemplate(item))
        private fun planRow(item: FitPlannedMeal) =
            FitJournalRow(PLAN, item.id, item.day, 0, FitPlanningCodec.encodePlan(item))
        private fun routineRow(item: FitRoutine) =
            FitJournalRow(ROUTINE, item.id, "", 0, FitPlanningCodec.encodeRoutine(item))
        private fun trainingRow(item: FitTraining) =
            FitJournalRow(TRAINING, item.id, item.day, 0, FitPlanningCodec.encodeTraining(item))
        private fun mealRow(meal: LoggedMeal, kind: String = MEAL) =
            FitJournalRow(kind, meal.id, meal.day, meal.calories, FitDiary.encodeMeals(listOf(meal)))
        private fun decodeMeal(row: FitJournalRow) = FitDiary.decodeMeals(row.payload).single()
        private fun decodeMealOrNull(row: FitJournalRow): LoggedMeal? =
            runCatching { decodeMeal(row) }.getOrNull()
        private fun decodeExerciseOrNull(row: FitJournalRow): LoggedExercise? =
            runCatching { decodeExercise(row) }.getOrNull()
        private fun exerciseRow(item: LoggedExercise) =
            FitJournalRow(EXERCISE, item.id, item.day, item.kcal, FitDiary.encodeExercises(listOf(item)))
        private fun decodeExercise(row: FitJournalRow) = FitDiary.decodeExercises(row.payload).single()
        private fun recipeRow(recipe: SavedRecipe) =
            FitJournalRow(RECIPE, recipe.id, "", 0, FitDiary.encodeRecipes(listOf(recipe)))
    }
}
