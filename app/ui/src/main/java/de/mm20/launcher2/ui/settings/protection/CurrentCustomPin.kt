package de.mm20.launcher2.ui.settings.protection

import de.mm20.launcher2.preferences.protection.CustomPinState

/** A PIN result applies only while the settings used for verification still match. */
internal suspend fun verifyCurrentCustomPin(
    readState: suspend () -> CustomPinState,
    matches: (String) -> Boolean,
): Boolean {
    val initial = readState()
    val hash = initial.pinHash
    if (!initial.usesCustomPin || hash.isNullOrBlank() || !matches(hash)) return false
    return readState() == initial
}
