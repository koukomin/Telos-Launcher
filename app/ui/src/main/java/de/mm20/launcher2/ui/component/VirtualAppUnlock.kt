package de.mm20.launcher2.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/** An authorization only applies while the observed protection setting is unchanged. */
@Composable
internal fun rememberVirtualAppUnlocked(protected: Boolean): MutableState<Boolean> =
    remember(protected) { mutableStateOf(false) }
