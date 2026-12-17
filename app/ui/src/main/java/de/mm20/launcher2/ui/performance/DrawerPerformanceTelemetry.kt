package de.mm20.launcher2.ui.performance

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** In-memory summary only. Frame samples are never stored or sent anywhere. */
internal object DrawerPerformanceTelemetry {
    data class Snapshot(
        val lastWindow: ScrollFramePolicy.Window? = null,
        val effectsReduced: Boolean = false,
    )

    private val mutableState = MutableStateFlow(Snapshot())
    val state = mutableState.asStateFlow()

    fun record(window: ScrollFramePolicy.Window) {
        mutableState.update { it.copy(lastWindow = window, effectsReduced = window.reduced) }
    }

    fun effectsRestored() {
        mutableState.update { it.copy(effectsReduced = false) }
    }
}
