package de.mm20.launcher2.ui.help

import de.mm20.launcher2.preferences.ui.theme.TelosThemePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStateTest {
    @Test fun showsOnFirstLaunchAndResumes() {
        assertTrue(OnboardingLogic.shouldShow(OnboardingLogic.NOT_STARTED, helpIntroShown = false))
        assertTrue(OnboardingLogic.shouldShow(OnboardingLogic.IN_PROGRESS, helpIntroShown = true))
        assertFalse(OnboardingLogic.shouldShow(OnboardingLogic.COMPLETED, helpIntroShown = true))
        assertFalse(OnboardingLogic.shouldShow(OnboardingLogic.SKIPPED, helpIntroShown = true))
        assertFalse(OnboardingLogic.shouldShow(OnboardingLogic.NOT_STARTED, helpIntroShown = true))
    }

    @Test fun doneOptionalStepsAreSkipped() {
        val steps = OnboardingLogic.visibleSteps(setOf("defaults", "permissions"))
        assertFalse(steps.any { it.id == "defaults" })
        assertTrue(steps.any { it.id == "preset" })
        assertEquals(OnboardingStep.Finish, steps.last())
    }

    @Test fun incompleteOnlySkippedAndNotDone() {
        val incomplete = OnboardingLogic.incomplete(
            skipped = listOf("defaults", "restore"), done = setOf("defaults"))
        assertEquals(listOf(OnboardingStep.Restore), incomplete)
    }

    @Test fun progressIsBounded() {
        assertEquals(0f, OnboardingLogic.progress(0, emptySet()), 0.001f)
        assertEquals(1f, OnboardingLogic.progress(99, emptySet()), 0.001f)
    }

    @Test fun lookRoundTripsForUndo() {
        val prefs = TelosThemePrefs()
        assertEquals(prefs, OnboardingLogic.decodeLook(OnboardingLogic.encodeLook(prefs)))
        assertNull(OnboardingLogic.decodeLook("garbage"))
        assertNull(OnboardingLogic.decodeLook(OnboardingLogic.encodeLook(prefs).substringBeforeLast("|") + "|invalid"))
        assertNull(OnboardingLogic.decodeLook("x".repeat(257)))
    }

    @Test fun presetsAreCompleteAndUnique() {
        assertEquals(5, TelosPresets.all.size)
        assertEquals(5, TelosPresets.all.map { it.id }.toSet().size)
        TelosPresets.all.forEach { preset ->
            assertTrue(preset.wallpaperStops.size >= 2)
            assertTrue(preset.gridColumns in 4..6)
            assertTrue(preset.dockColumns in 4..6)
        }
    }
}
