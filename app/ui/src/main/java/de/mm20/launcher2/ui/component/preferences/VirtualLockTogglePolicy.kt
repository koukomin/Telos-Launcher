package de.mm20.launcher2.ui.component.preferences

internal enum class VirtualLockToggleAction { Ignore, Configure, Enable, Authenticate }

/** INVARIANT: disabling a saved virtual-app lock requires a successful authentication. */
internal fun virtualLockToggleAction(current: Boolean?, requested: Boolean, configured: Boolean?): VirtualLockToggleAction = when {
    current == null || configured == null || current == requested -> VirtualLockToggleAction.Ignore
    !requested -> VirtualLockToggleAction.Authenticate
    !configured -> VirtualLockToggleAction.Configure
    else -> VirtualLockToggleAction.Enable
}
