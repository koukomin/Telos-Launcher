package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitViewModelTest {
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

    @Test
    fun takenCheckPersistsForItsDayAndCanBeToggledAgainTheNextDay() {
        val vm = FitViewModel()
        val item = MedicationItem(name = "Test medication", dosage = "Label text", time = "08:00")
        vm.saveMedication(item)
        vm.toggleMedication(item.id, day = "2026-12-15")
        val restored = FitDiary.decodeMedications(FitDiary.encodeMedications(vm.medications.value)).single()
        assertEquals(item.copy(takenDay = "2026-12-15"), restored)
        vm.saveMedication(restored)
        vm.toggleMedication(item.id, day = "2026-12-16")
        assertEquals("2026-12-16", vm.medications.value.single().takenDay)
        vm.toggleMedication(item.id, day = "2026-12-16")
        assertEquals(null, vm.medications.value.single().takenDay)
        vm.removeMedication(item.id)
        assertTrue(vm.medications.value.isEmpty())
    }
}
