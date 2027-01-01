package de.mm20.launcher2.ui

import android.content.Context
import de.mm20.launcher2.ui.comms.CommsWidgetTheme

/** App shell owns the process scope; the feature owns its RemoteViews. */
suspend fun observeCommsWidgetTheme(context: Context) = CommsWidgetTheme.observe(context)
