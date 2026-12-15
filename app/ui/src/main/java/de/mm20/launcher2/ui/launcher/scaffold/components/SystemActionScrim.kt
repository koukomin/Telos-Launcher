package de.mm20.launcher2.ui.launcher.scaffold.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import de.mm20.launcher2.ui.launcher.scaffold.LauncherScaffoldState

internal fun Modifier.systemActionScrim(state: LauncherScaffoldState): Modifier =
    composed {
        val color = MaterialTheme.colorScheme.scrim
        Modifier.drawWithContent {
            drawContent()
            drawRect(
                color = color.copy(alpha = 0.5f * (state.currentProgress * 2f).coerceAtMost(1f))
            )
        }
    }
