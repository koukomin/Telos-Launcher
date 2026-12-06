package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitViewModelTest {
    @Test
    fun startsWithSampleMealsOrActivity() {
        val vm = FitViewModel()
        assertEquals(0, vm.steps.value)
        assertEquals(1250, vm.waterIntake.value)
        assertTrue(vm.loggedMeals.value.isEmpty())
        assertEquals(72, vm.heartRate.value)
        assertEquals(7.5f, vm.sleepHours.value!!, 0.01f)
        assertEquals(74.5f, vm.weight.value!!, 0.01f)
    }
}
