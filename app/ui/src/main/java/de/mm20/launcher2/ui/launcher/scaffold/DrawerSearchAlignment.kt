package de.mm20.launcher2.ui.launcher.scaffold

import androidx.compose.ui.Alignment

internal fun drawerSearchAlignment(wide: Boolean, start: Boolean, top: Boolean): Alignment = when {
    !wide && top -> Alignment.TopCenter
    !wide -> Alignment.BottomCenter
    top && start -> Alignment.TopStart
    top -> Alignment.TopEnd
    start -> Alignment.BottomStart
    else -> Alignment.BottomEnd
}
