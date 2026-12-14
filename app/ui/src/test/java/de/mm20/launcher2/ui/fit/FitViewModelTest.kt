package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitViewModelTest {
    @Test
    fun applyingRecipePreservesSeparateEntriesOnSelectedDays() {
        val vm = FitViewModel()
        val meal = LoggedMeal(name = "Rice", calories = 130, protein = 2f, carbs = 28f, fat = 0f, category = "lunch")
        val recipe = SavedRecipe(name = "Lunch", items = listOf(meal))

        vm.applyRecipe(recipe, day = "2026-12-01")
        vm.applyRecipe(recipe, day = "2026-12-02")

        val entries = vm.loggedMeals.value
        assertEquals(listOf("2026-12-01", "2026-12-02"), entries.map { it.day })
        assertEquals(listOf(130, 130), entries.map { it.calories })
        assertEquals(2, entries.map { it.id }.toSet().size)
        assertTrue(entries.none { it.id == meal.id })
    }

    @Test
    fun undoOnlyRemovesLatestWaterAdditionAndResetClearsUndo() {
        val vm = FitViewModel()
        vm.addWater(250)
        vm.addWater(500)
        vm.undoWater()
        assertEquals(250, vm.waterIntake.value)
        vm.addWater(500)
        vm.resetWater()
        vm.undoWater()
        assertEquals(0, vm.waterIntake.value)
    }

    @Test
    fun startsWithSampleMealsOrActivity() {
        val vm = FitViewModel()
        assertEquals(0, vm.steps.value)
        assertEquals(0, vm.waterIntake.value)
        assertTrue(vm.loggedMeals.value.isEmpty())
        assertEquals(null, vm.heartRate.value)
        assertEquals(null, vm.sleepHours.value)
        assertEquals(null, vm.weight.value)
    }

    @Test
    fun logsAndRemovesMealsById() {
        val vm = FitViewModel()
        val meal = LoggedMeal(name = "Rice", calories = 130, protein = 2f, carbs = 28f, fat = 0f, category = "lunch", grams = 100)
        vm.addMeal(meal)
        assertEquals(1, vm.loggedMeals.value.size)
        assertEquals("lunch", vm.loggedMeals.value.single().category)
        vm.removeMeal(meal.id)
        assertTrue(vm.loggedMeals.value.isEmpty())
    }

    @Test
    fun logsSupplementsAndExerciseSeparately() {
        val vm = FitViewModel()
        vm.addMeal(LoggedMeal(name = "Vitamin D3", calories = 0, protein = 0f, carbs = 0f, fat = 0f, category = "supplement", isSupplement = true, dose = "2000 IU"))
        vm.addExercise(LoggedExercise(name = "Walk", minutes = 30, kcal = 140))
        assertEquals(1, vm.todaysSupplements().size)
        assertEquals(1, vm.todaysExercises().size)
        assertTrue(vm.todaysMeals().isEmpty())
        assertEquals(140, FitDiary.exercisePresetKcal("walk", 30))
    }
}
