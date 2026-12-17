package de.mm20.launcher2.ui.component.preferences

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape

@Composable
internal fun groupedPreferenceShape(index: Int, total: Int): Shape {
    if (total == 1) {
        return MaterialTheme.shapes.medium
    }

    if (total > 1 && index > 0 && index < total - 1) {
        return MaterialTheme.shapes.extraSmall
    }

    val xs = MaterialTheme.shapes.extraSmall
    val md = MaterialTheme.shapes.medium

    if (index == 0) {
        return xs.copy(
            topStart = md.topStart,
            topEnd = md.topEnd
        )
    } else {
        return xs.copy(
            bottomStart = md.bottomStart,
            bottomEnd = md.bottomEnd
        )
    }
}
