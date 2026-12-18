package de.mm20.launcher2.ui.modifier

import androidx.annotation.FloatRange
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.verticalScrims(
    enabled: Boolean = true,
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
    /**
     * How strong the fading effect should be.
     * If 1, edges will be completely transparent.
     * If 0, the modifier will have no effect at all.
     */
    @FloatRange(from = 0.0, to = 1.0, fromInclusive = true, toInclusive = true) amount: Float = 1f
): Modifier = verticalEdgeGradient(enabled, top, bottom, amount, mask = false)
