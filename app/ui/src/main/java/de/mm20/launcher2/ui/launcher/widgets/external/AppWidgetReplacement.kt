package de.mm20.launcher2.ui.launcher.widgets.external

import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.AtAGlanceWidget
import de.mm20.launcher2.widgets.BatteryWidget
import de.mm20.launcher2.widgets.CalendarWidget
import de.mm20.launcher2.widgets.FitWidget
import de.mm20.launcher2.widgets.FreezeWidget
import de.mm20.launcher2.widgets.MusicWidget
import de.mm20.launcher2.widgets.NotesWidget
import de.mm20.launcher2.widgets.PluginWidget
import de.mm20.launcher2.widgets.RemindersWidget
import de.mm20.launcher2.widgets.SystemWidget
import de.mm20.launcher2.widgets.WeatherWidget
import de.mm20.launcher2.widgets.Widget

internal fun replaceAppWidget(widget: AppWidget, replacement: Widget): Widget =
    when (replacement) {
        is AppWidget -> widget.copy(
            config = widget.config.copy(
                widgetId = replacement.config.widgetId
            )
        )

        is WeatherWidget -> replacement.copy(id = widget.id)
        is MusicWidget -> replacement.copy(id = widget.id)
        is CalendarWidget -> replacement.copy(id = widget.id)
        is AppsWidget -> replacement.copy(id = widget.id)
        is NotesWidget -> replacement.copy(id = widget.id)
        is BatteryWidget -> replacement.copy(id = widget.id)
        is SystemWidget -> replacement.copy(id = widget.id)
        is RemindersWidget -> replacement.copy(id = widget.id)
        is FreezeWidget -> replacement.copy(id = widget.id)
        is PluginWidget -> replacement.copy(id = widget.id)
        is AtAGlanceWidget -> replacement.copy(id = widget.id)
        is FitWidget -> replacement.copy(id = widget.id)
    }
