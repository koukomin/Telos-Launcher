package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.room.Room
import de.mm20.launcher2.database.fit.FitJournalDatabase
import de.mm20.launcher2.services.health.FitShareIssue
import de.mm20.launcher2.services.health.FitShareStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class FitJournalMigrationTest {
    @Test
    fun importsMealsSavedFoodsAndRecipesOnceAndUpdatesIndividualRows() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val legacy = context.getSharedPreferences("fit_migration_test", Context.MODE_PRIVATE)
        legacy.edit().clear().commit()
        val day = "2026-12-15"
        val olderDay = "2026-12-14"
        val meal = LoggedMeal(
            id = "catalog-sample", name = "Rice", calories = 200, protein = 5f, carbs = 30f, fat = 2f,
            category = "lunch", day = day, facts = mapOf("kcal" to 200f, "fiber" to 0f),
        )
        val older = meal.copy(id = "older", name = "Oats", day = olderDay)
        val favorite = meal.copy(id = "saved", favorite = true)
        val exercise = LoggedExercise("walk", "Walk", 30, 120, day)
        val recipe = SavedRecipe("recipe", "Rice bowl", listOf(meal))
        legacy.edit()
            .putString("meals", FitDiary.encodeMeals(listOf(older, meal)))
            .putString("library", FitDiary.encodeMeals(listOf(favorite)))
            .putString("recipes", FitDiary.encodeRecipes(listOf(recipe)))
            .putString("exercises", FitDiary.encodeExercises(listOf(exercise)))
            .commit()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        try {
            val repository = FitJournalRepository(db, legacy)
            repository.prepare()
            assertEquals(listOf(meal), repository.observeDay(day).first())
            assertEquals(listOf(older), repository.observeDay(olderDay).first())
            assertEquals(listOf(favorite), repository.observeLibrary().first())
            assertEquals(listOf(recipe), repository.observeRecipes().first())
            assertEquals(listOf(exercise), repository.observeExercise(day).first())
            assertEquals(mapOf(day to 200, olderDay to 200), repository.observeDays().first())

            val edited = FitNutritionFacts.resize(meal, 75.5, "lunch", keepId = true)
            val undo = requireNotNull(repository.edit(edited))
            assertEquals(edited, repository.observeDay(day).first().single())
            assertEquals(older, repository.observeDay(olderDay).first().single())
            FitJournalRepository(db, legacy).prepare()
            assertEquals(edited, repository.observeDay(day).first().single())
            repository.undo(undo)
            assertEquals(meal, repository.observeDay(day).first().single())

            val newer = FitNutritionFacts.resize(meal, 80.25, "lunch", keepId = true)
            repository.edit(newer)
            repository.undo(undo)
            assertEquals(newer, repository.observeDay(day).first().single())
            val deletion = requireNotNull(repository.remove(newer.id))
            assertTrue(repository.observeDay(day).first().isEmpty())
            repository.undo(deletion)
            assertEquals(newer, repository.observeDay(day).first().single())
        } finally {
            db.close()
            legacy.edit().clear().commit()
        }
    }

    @Test
    fun incompleteImportDoesNotMarkOrWriteTheDiary() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val legacy = context.getSharedPreferences("fit_failed_migration_test", Context.MODE_PRIVATE)
        val meal = LoggedMeal(id = "untouched", name = "Rice", calories = 200, protein = 5f, carbs = 30f, fat = 2f, category = "lunch")
        legacy.edit().clear().putString("meals", FitDiary.encodeMeals(listOf(meal))).putString("recipes", "[null]").commit()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        try {
            val repository = FitJournalRepository(db, legacy)
            try {
                repository.prepare()
                fail("Expected invalid legacy row to stop migration")
            } catch (_: IllegalStateException) {}
            assertTrue(db.journal().all("meal").isEmpty())
            assertNull(db.journal().find("meta", "legacy_import"))
            assertEquals(FitDiary.encodeMeals(listOf(meal)), legacy.getString("meals", null))
            legacy.edit().putString("recipes", "[]").commit()
            repository.prepare()
            assertEquals(listOf(meal), repository.observeDay(meal.day).first())
        } finally {
            db.close()
            legacy.edit().clear().commit()
        }
    }

    @Test
    fun restorePreviewPreservesExistingFoodAndAppliesOnlyNewIds() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        try {
            val legacy = context.getSharedPreferences("fit_backup_test", Context.MODE_PRIVATE)
            val repository = FitJournalRepository(db, legacy)
            val original = personalFood(null, "Original", "5203159030651", 100.0, mapOf("kcal" to 88f))
            repository.savePersonalFood(original)
            val duplicate = personalFood(null, "Duplicate", "5203159030651", 100.0, mapOf("kcal" to 300f))
            val meal = LoggedMeal(name = "Meal", calories = 7, protein = 0f, carbs = 0f, fat = 0f, category = "snack")
            val backup = FitBackup(foods = listOf(duplicate), meals = listOf(meal))
            assertEquals(FitRestoreCount(1, 1), repository.restoreBackup(backup, apply = false))
            assertTrue(repository.observeDay(meal.day).first().isEmpty())
            assertEquals(FitRestoreCount(1, 1), repository.restoreBackup(backup, apply = true))
            assertEquals(FitRestoreCount(0, 2), repository.restoreBackup(backup, apply = true))
            assertEquals(listOf(original), repository.observePersonalFoods().first())
        } finally { db.close() }
    }

    @Test
    fun outboundWaterAndWorkoutsAreOptInAndDoNotLoseANewerQueuedEdit() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val legacy = context.getSharedPreferences("fit_sync_test", Context.MODE_PRIVATE)
        legacy.edit().clear().putInt("water_2026-12-14", 125).commit()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        try {
            val repository = FitJournalRepository(db, legacy)
            val date = "2026-12-15"
            assertEquals(125, repository.observeWater("2026-12-14").first())
            repository.changeWater(date, 125)
            assertTrue(repository.pendingShares().isEmpty())
            repository.setSharing(true)
            repository.changeWater(date, 125)
            val first = repository.pendingShares().single()
            assertEquals("250", first.entry)
            repository.changeWater(date, -100)
            val later = repository.pendingShares().single()
            assertEquals(first.clientId, later.clientId)
            assertTrue(later.version > first.version)
            repository.acknowledgeShare(first)
            assertEquals(later, repository.pendingShares().single())
            val workout = LoggedExercise("trace", "Walk", 20, 100, date, "walk")
            repository.saveExercise(workout)
            val exercise = repository.pendingShares().single { it.id == workout.id }
            repository.removeExercise(workout.id)
            val deletion = repository.pendingShares().single { it.id == workout.id }
            assertEquals(exercise.clientId, deletion.clientId)
            assertNull(deletion.entry)
            repository.setSharing(false)
            assertTrue(repository.pendingShares().isEmpty())
            assertEquals(150, repository.observeWater(date).first())
        } finally {
            db.close()
            legacy.edit().clear().commit()
        }
    }
    @Test
    fun planningStaysSeparateUntilExplicitLoggingAndUndoReopensThePlan() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        try {
            val repository = FitJournalRepository(db, context.getSharedPreferences("fit_planner_test", Context.MODE_PRIVATE))
            val day = "2026-12-15"
            val meal = LoggedMeal(name = "Oats", calories = 190, protein = 6f, carbs = 30f, fat = 4f, category = "snack")
            val template = FitMealTemplate(title = "Breakfast", meals = listOf(meal))
            repository.saveTemplate(template)
            val plan = FitPlannedMeal(day = day, title = template.title, category = "breakfast", meals = template.meals)
            repository.savePlan(plan)
            assertTrue(repository.observeDay(day).first().isEmpty())
            assertNull(repository.logPlan(plan.id, "2026-12-14"))
            val undo = requireNotNull(repository.logPlan(plan.id, day))
            assertEquals(190, repository.observeDays().first()[day])
            assertEquals("breakfast", repository.observeDay(day).first().single().category)
            assertNull(repository.logPlan(plan.id, day))
            val backup = FitBackupCodec.decode(FitBackupCodec.encode(repository.backupSnapshot()))
            assertEquals(listOf(template), backup.templates)
            assertEquals(undo.added.map { it.id }, backup.plans.single().loggedIds)
            repository.undo(undo)
            assertTrue(repository.observeDay(day).first().isEmpty())
            assertTrue(repository.observePlans(day, day).first().single().loggedIds.isEmpty())
            assertNotNull(repository.logPlan(plan.id, day))
        } finally { db.close() }
    }

    @Test
    fun trainingCreatesOneDiarySummaryAndPreservesSetHistoryAndQueueState() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        try {
            val repository = FitJournalRepository(db, context.getSharedPreferences("fit_training_test", Context.MODE_PRIVATE))
            val day = "2026-12-15"
            val sets = listOf(FitTrainingSet("Squat", 8, 40.0), FitTrainingSet("Squat", 6, 42.5))
            val routine = FitRoutine(title = "Strength", moves = listOf(FitRoutineMove("Squat", 2, 8, 40.0)))
            val session = FitTraining("session", routine.title, day, sets)
            repository.saveRoutine(routine)
            repository.setSharing(true)
            repository.saveTraining(session, 25, 10000L)
            assertEquals(25, repository.observeExercise(day).first().single().minutes)
            assertEquals(sets, FitPlanningCodec.previousSets(repository.observeTraining().first(), " squat "))
            val backup = FitBackupCodec.decode(FitBackupCodec.encode(repository.backupSnapshot()))
            assertEquals(listOf(routine), backup.routines)
            assertEquals(listOf(session), backup.training)
            val event = repository.pendingShares().single()
            repository.saveShareIssue(FitShareIssue.Permission)
            assertEquals(FitShareStatus(1, issue = FitShareIssue.Permission), repository.observeShareStatus().first())
            repository.acknowledgeShare(event)
            val synced = repository.observeShareStatus().first()
            assertEquals(0, synced.pending)
            assertNotNull(synced.lastSent)
            assertNull(synced.issue)
            repository.removeExercise(session.id)
            assertTrue(repository.observeTraining().first().isEmpty())
            assertNull(repository.pendingShares().single().entry)
        } finally { db.close() }
    }


    @Test fun gpsCoordinatesStayOutsideDiaryBackupAndRemovingThemKeepsSummary() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, FitJournalDatabase::class.java).build()
        val prefs = context.getSharedPreferences("fit_gps_test", Context.MODE_PRIVATE)
        val routes = FitRouteStore(context)
        val repository = FitJournalRepository(db, prefs, routes)
        val date = "2026-12-16"
        val point = FitGpsPoint(37.980123, 23.730321, 5000L)
        val track = FitGpsTrack(kind = "run", elapsedSeconds = 550, metres = 900.0, points = listOf(point),
            laps = listOf(FitGpsLap(300, 500.0)))
        val exercise = LoggedExercise(track.id, "Run", 10, 0, date, "run")
        try {
            repository.setSharing(true)
            repository.saveGps(exercise, track)
            assertTrue(repository.observeGpsRange(date, date).first().getValue(track.id).points.isEmpty())
            assertEquals(listOf(point), repository.observeGpsRoute(track.id).first()!!.points)
            assertFalse(FitBackupCodec.encode(repository.backupSnapshot()).contains("37.980123"))
            assertFalse(repository.pendingShares().single().entry.orEmpty().contains("37.980123"))
            repository.deleteGpsRoute(track.id)
            val remaining = repository.observeGpsRoute(track.id).first()!!
            assertEquals(track.metres, remaining.metres, 0.0)
            assertEquals(track.laps, remaining.laps)
            assertTrue(remaining.points.isEmpty())
            assertTrue(routes.read(track.id).isEmpty())
            assertEquals(listOf(exercise), repository.observeExercise(date).first())
            repository.removeExercise(track.id)
            assertNull(repository.observeGpsRoute(track.id).first())
        } finally {
            routes.delete(track.id)
            db.close()
            prefs.edit().clear().commit()
        }
    }

}
