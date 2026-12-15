package de.mm20.launcher2.ui.settings.shapes

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import de.mm20.launcher2.themes.shapes.CornerStyle

internal fun previewCornerShape(
    cornerStyle: CornerStyle,
    topStart: Dp,
    topEnd: Dp,
    bottomEnd: Dp,
    bottomStart: Dp,
): CornerBasedShape = when (cornerStyle) {
    CornerStyle.Cut -> CutCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )
    CornerStyle.Rounded -> RoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )
}
