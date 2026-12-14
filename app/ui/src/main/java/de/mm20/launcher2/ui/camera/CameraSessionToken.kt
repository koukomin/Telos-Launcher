package de.mm20.launcher2.ui.camera

// INVARIANT: Callbacks from an older binding or foreground session cannot update current controls.
internal class CameraSessionToken {
    @Volatile private var current = Any()

    fun snapshot(): Any = current
    fun invalidate() { current = Any() }
    fun accepts(token: Any): Boolean = token === current
}
