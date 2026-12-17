package de.mm20.launcher2.ui.launcher.sheets

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.themes.colors.atTone
import de.mm20.launcher2.ui.component.DismissableBottomSheet
import de.mm20.launcher2.ui.component.dragndrop.rememberLazyDragAndDropListState
import de.mm20.launcher2.ui.ktx.toDp
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.AtAGlanceWidget
import de.mm20.launcher2.widgets.BatteryWidget
import de.mm20.launcher2.widgets.CalendarWidget
import de.mm20.launcher2.widgets.FreezeWidget
import de.mm20.launcher2.widgets.MusicWidget

import de.mm20.launcher2.widgets.NotesWidget
import de.mm20.launcher2.widgets.RemindersWidget
import de.mm20.launcher2.widgets.SystemWidget
import de.mm20.launcher2.widgets.WeatherWidget
import de.mm20.launcher2.widgets.Widget
import kotlinx.collections.immutable.toImmutableList

@Composable
fun ConfigureWidgetSheet(
    expanded: Boolean,
    widget: Widget,
    onWidgetUpdated: (Widget) -> Unit,
    onDismiss: () -> Unit,
) {
    DismissableBottomSheet(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (widget is AppWidget) 8.dp else 16.dp, vertical = 16.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            when (widget) {
                is WeatherWidget -> ConfigureWeatherWidget(widget, onWidgetUpdated)
                is AppWidget -> ConfigureAppWidget(widget, onWidgetUpdated)
                is CalendarWidget -> ConfigureCalendarWidget(widget, onWidgetUpdated)
                is AppsWidget -> ConfigureFavoritesWidget(widget, onWidgetUpdated)
                is MusicWidget -> ConfigureMusicWidget(widget, onWidgetUpdated)
                is NotesWidget -> ConfigureNotesWidget(widget, onWidgetUpdated)
                is BatteryWidget -> {}
                is SystemWidget -> {}
                is RemindersWidget -> ConfigureRemindersWidget(widget, onWidgetUpdated)
                is FreezeWidget -> {}
                is de.mm20.launcher2.widgets.PluginWidget -> {}
                is AtAGlanceWidget -> {}
                is de.mm20.launcher2.widgets.FitWidget -> {}
            }
        }

    }
}
