package de.mm20.launcher2.ui.store

import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.data.store.installer.StoreTerminalLogs

private val TerminalGreen = Color(0xFF00FF66)
private val TerminalCyan = Color(0xFF00F2FE)
private val DarkTerminalBg = Color(0xFF08090D)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CyberTerminalSheet(
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    if (!expanded) return
    val logs by StoreTerminalLogs.logs.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DarkTerminalBg,
        contentColor = TerminalGreen,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.7f)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(I18nR.string.cfit_store_terminal_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = TerminalCyan,
                        letterSpacing = 1.5.sp,
                    )
                }
                Row {
                    TextButton(onClick = { confirmClear = true }, enabled = logs.isNotEmpty()) {
                        Text(stringResource(I18nR.string.au23_rp_clear), color = if (logs.isEmpty()) Color(0xFF78909C) else Color(0xFFB0BEC5), fontFamily = FontFamily.Monospace)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .border(1.dp, TerminalCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                if (logs.isEmpty()) {
                    Text(
                        text = stringResource(I18nR.string.cfit_store_terminal_empty),
                        color = Color(0xFFB0BEC5),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(logs) { line ->
                            Text(
                                text = line,
                                color = if (line.contains("ERROR")) Color(0xFFFF5252) else TerminalGreen,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(I18nR.string.cfit_store_terminal_clear_title)) },
            text = { Text(stringResource(I18nR.string.cfit_store_terminal_clear_body, logs.size)) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; StoreTerminalLogs.clear() }) {
                    Text(stringResource(I18nR.string.au23_rp_clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}
