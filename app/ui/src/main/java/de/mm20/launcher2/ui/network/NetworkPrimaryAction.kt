package de.mm20.launcher2.ui.network

import de.mm20.launcher2.network.NetState

/** Android consent and tunnel startup are distinct. A stale consent state can be retried. */
internal fun networkPrimaryActionStops(state: NetState, permissionInFlight: Boolean): Boolean =
    state is NetState.On || state is NetState.Starting ||
        (state is NetState.NeedsPermission && permissionInFlight)
