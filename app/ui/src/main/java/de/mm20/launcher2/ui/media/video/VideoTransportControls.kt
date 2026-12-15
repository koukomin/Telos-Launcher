package de.mm20.launcher2.ui.media.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val SideTarget = 48.dp
private val PlayTarget = 56.dp
private val MaxGap = 24.dp

// INVARIANT: Both sides use the same space, so Play/Pause stays centered at either queue boundary.
@Composable
internal fun VideoTransportControls(
    previous: (@Composable () -> Unit)?,
    rewind: @Composable () -> Unit,
    playPause: @Composable () -> Unit,
    forward: @Composable () -> Unit,
    next: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val hasQueueNavigation = previous != null || next != null
    val centerRowMinWidth = PlayTarget + SideTarget * 2
    val queueRowMinWidth = centerRowMinWidth + SideTarget * 2
    val rowMaxWidth = if (hasQueueNavigation) queueRowMinWidth + MaxGap * 4 else centerRowMinWidth + MaxGap * 2

    BoxWithConstraints(modifier.widthIn(max = rowMaxWidth).fillMaxWidth()) {
        val stackQueueButtons = hasQueueNavigation && this.maxWidth < queueRowMinWidth
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = if (stackQueueButtons) centerRowMinWidth + MaxGap * 2 else rowMaxWidth)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (stackQueueButtons) {
                Column {
                    TransportSlot(rewind)
                    TransportSlot(previous)
                }
            } else {
                if (hasQueueNavigation) TransportSlot(previous)
                TransportSlot(rewind)
            }
            Box(Modifier.size(PlayTarget), contentAlignment = Alignment.Center) { playPause() }
            if (stackQueueButtons) {
                Column {
                    TransportSlot(forward)
                    TransportSlot(next)
                }
            } else {
                TransportSlot(forward)
                if (hasQueueNavigation) TransportSlot(next)
            }
        }
    }
}

@Composable
private fun TransportSlot(content: (@Composable () -> Unit)?) {
    Box(Modifier.size(SideTarget), contentAlignment = Alignment.Center) { content?.invoke() }
}
