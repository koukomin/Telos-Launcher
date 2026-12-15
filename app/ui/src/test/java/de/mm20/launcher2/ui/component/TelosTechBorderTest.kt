package de.mm20.launcher2.ui.component

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TelosTechBorderTest {
    @Test fun orbitMovesColorsWithoutBreakingTheGradientSeam() {
        val palette = listOf(Color.Cyan, Color.Magenta, Color.Green)
        val start = orbitingBorderColors(palette, 0f)
        val quarter = orbitingBorderColors(palette, 0.25f)
        assertEquals(start.first(), start.last())
        assertEquals(quarter.first(), quarter.last())
        assertEquals(start, orbitingBorderColors(palette, 1f))
        assertNotEquals(start, quarter)
    }

    @Test fun reducedMotionKeepsOffAndMakesAnimatedEffectsSolid() {
        assertEquals(TelosTechBorderEffect.Off, TelosTechBorderEffect.Off.withReducedMotion(true))
        assertEquals(TelosTechBorderEffect.Solid, TelosTechBorderEffect.Sweep.withReducedMotion(true))
        assertEquals(TelosTechBorderEffect.Solid, TelosTechBorderEffect.Pulse.withReducedMotion(true))
        assertEquals(TelosTechBorderEffect.Solid, TelosTechBorderEffect.Chase.withReducedMotion(true))
        assertEquals(TelosTechBorderEffect.Chase, TelosTechBorderEffect.Chase.withReducedMotion(false))
    }
}
