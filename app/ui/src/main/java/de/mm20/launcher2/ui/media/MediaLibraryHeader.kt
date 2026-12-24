package de.mm20.launcher2.ui.media

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.virtualAppElevated
import de.mm20.launcher2.ui.layout.UiSpacing

/** Viewer tabs own their actions and state; the host supplies the common library chrome. */
internal val LocalViewerLibraryHeader = staticCompositionLocalOf<
    (@Composable (String, String?, (() -> Unit)?, @Composable RowScope.() -> Unit) -> Unit)?
> { null }

/** The same readable, tonal panel over the existing wallpaper backing in Media and Viewer. */
@Composable
internal fun MediaLibraryHeader(
    title: String,
    status: String?,
    leading: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit,
    keepActionsInline: Boolean = false,
    titleContent: (@Composable () -> Unit)? = null,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Small, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = virtualAppElevated(),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Small, vertical = 4.dp)) {
            val width = maxWidth
            val fontScale = LocalDensity.current.fontScale
            val compact = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.compactLibraryChrome(maxHeight.value, fontScale)
            val actionsBelow = !keepActionsInline && !compact &&
                width < 400.dp * fontScale && maxHeight >= 320.dp

            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    leading()
                    Box(Modifier.weight(1f).padding(horizontal = UiSpacing.Small, vertical = 4.dp)) {
                        if (titleContent != null) titleContent() else {
                            Column {
                                Text(
                                    title,
                                    modifier = Modifier.semantics { heading() },
                                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                    maxLines = if (compact) 1 else 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!status.isNullOrBlank()) {
                                    Text(status, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (!actionsBelow) {
                        LibraryActionStrip(Modifier.widthIn(max = width / 2), actions)
                    }
                }
                if (actionsBelow) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        LibraryActionStrip(Modifier, actions)
                    }
                }
                below()
            }
        }
    }
}

@Composable
private fun LibraryActionStrip(modifier: Modifier, actions: @Composable RowScope.() -> Unit) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        content = actions,
    )
}

@Composable
internal fun MediaLibraryFilters(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = UiSpacing.Small),
        horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
        content = content,
    )
}
