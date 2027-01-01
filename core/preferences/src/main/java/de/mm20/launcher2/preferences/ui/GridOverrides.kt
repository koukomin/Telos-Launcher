package de.mm20.launcher2.preferences.ui

/** Null means inherit; equality with the current default never removes an explicit override. */
internal data class GridOverrides(val columns: Int?, val iconSize: Int?) {
    val enabled: Boolean get() = columns != null || iconSize != null

    /** Preserve independent inheritance of columns (including the drawer's adaptive columns). */
    fun withEnabled(enabled: Boolean, defaultIconSize: Int): GridOverrides = when {
        !enabled -> GridOverrides(null, null)
        this.enabled -> this
        else -> copy(iconSize = defaultIconSize)
    }
}
