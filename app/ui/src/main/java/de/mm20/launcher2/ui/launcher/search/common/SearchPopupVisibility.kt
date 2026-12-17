package de.mm20.launcher2.ui.launcher.search.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.shrinkOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntRect

@Composable
internal fun SearchPopupVisibility(
    show: MutableTransitionState<Boolean>,
    origin: IntRect,
    alignment: Alignment,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visibleState = show,
        enter = expandIn(
            animationSpec = tween(300),
            expandFrom = alignment,
        ) { origin.size },
        exit = shrinkOut(
            animationSpec = tween(300),
            shrinkTowards = alignment,
        ) { origin.size },
        content = content,
    )
}
