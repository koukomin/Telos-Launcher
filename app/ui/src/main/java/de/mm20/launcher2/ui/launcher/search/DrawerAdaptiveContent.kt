package de.mm20.launcher2.ui.launcher.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy

@Composable
internal fun DrawerAdaptiveContent(
    showFilters: Boolean,
    reverse: Boolean,
    paddingValues: PaddingValues,
    modifier: Modifier = Modifier,
    filters: @Composable (Modifier) -> Unit,
    results: @Composable (PaddingValues, Boolean) -> Unit,
) {
    BoxWithConstraints(modifier = modifier.padding(horizontal = 8.dp)) {
        val direction = LocalLayoutDirection.current
        val start = paddingValues.calculateStartPadding(direction)
        val end = paddingValues.calculateEndPadding(direction)
        val width = (maxWidth - start - end).value.coerceAtLeast(0f)
        val height = (maxHeight - paddingValues.calculateTopPadding() - paddingValues.calculateBottomPadding()).value.coerceAtLeast(0f)
        val wide = AdaptiveLayoutPolicy.sideBySide(width, height, LocalDensity.current.fontScale)
        val twoPane = showFilters && wide
        val childPadding = if (twoPane) PaddingValues(top = paddingValues.calculateTopPadding(), bottom = paddingValues.calculateBottomPadding()) else paddingValues
        Row(Modifier.fillMaxSize().then(if (twoPane) Modifier.padding(start = start, end = end) else Modifier)) {
            if (twoPane) {
                Box(Modifier.weight(1f).fillMaxHeight().padding(childPadding),
                    contentAlignment = if (reverse) Alignment.BottomCenter else Alignment.TopCenter) {
                    filters(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp), MaterialTheme.shapes.medium)
                        .padding(12.dp))
                }
                Spacer(Modifier.width(AdaptiveLayoutPolicy.Gap.dp))
            }
            AnimatedContent(showFilters && !twoPane, modifier = Modifier.weight(1f).fillMaxHeight()) { singlePaneFilters ->
                if (singlePaneFilters) {
                    Box(Modifier.fillMaxSize().padding(childPadding),
                        contentAlignment = if (reverse) Alignment.BottomCenter else Alignment.TopCenter) {
                        filters(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 4.dp)
                            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp), MaterialTheme.shapes.medium)
                            .padding(12.dp))
                    }
                } else results(childPadding, wide)
            }
        }
    }
}
