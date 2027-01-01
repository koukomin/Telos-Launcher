package de.mm20.launcher2.appmanagement.stealth

/**
 * Unknown or externally changed values are never replaced with guessed defaults.
 * A restore may undo only a complete, verified write made by this feature.
 */
internal data class DebugFlagState(val development: Int, val usb: Int, val wireless: Int) {
    val known: Boolean get() = listOf(development, usb, wireless).all { it == 0 || it == 1 }
    val allOff: Boolean get() = development == 0 && usb == 0 && wireless == 0
}

internal fun isExplicitCloakPackage(packageName: String, optedIn: Set<String>): Boolean =
    packageName.isNotBlank() && packageName in optedIn

internal fun canRestoreOwnedFlags(
    saved: DebugFlagState?,
    current: DebugFlagState,
    appliedVerified: Boolean,
    liveOwner: Boolean,
    explicitRestore: Boolean,
): Boolean = saved?.known == true &&
    appliedVerified &&
    current.allOff &&
    (liveOwner || explicitRestore)
