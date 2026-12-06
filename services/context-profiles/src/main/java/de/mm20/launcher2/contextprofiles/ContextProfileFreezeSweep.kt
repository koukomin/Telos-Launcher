package de.mm20.launcher2.contextprofiles

import de.mm20.launcher2.preferences.ContextProfile

fun interface ContextProfileFreezeSweep {
    suspend fun run(packages: Set<String>?)
}

internal suspend fun sweepOnProfileChange(
    previous: ContextProfile?,
    active: ContextProfile?,
    entering: Boolean,
    sweep: ContextProfileFreezeSweep,
) {
    if (previous?.id == active?.id) return
    val profile = (if (entering) active else previous) ?: return
    if (if (entering) profile.freezeOnEnter else profile.freezeOnExit) {
        sweep.run(profile.freezeSweepPackages.takeIf { it.isNotEmpty() })
    }
}
