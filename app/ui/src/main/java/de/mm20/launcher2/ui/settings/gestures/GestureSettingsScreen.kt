package de.mm20.launcher2.ui.settings.gestures
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.FeatureFlags
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.preferences.GestureAction
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.serialization.Serializable

@Serializable
data object GesturesSettingsRoute : NavKey

@Composable
fun GestureSettingsScreen() {
    val viewModel: GestureSettingsScreenVM = viewModel()

    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle(null)
    val hasAttemptedPermissionRequest by viewModel.hasAttemptedPermissionRequest.collectAsStateWithLifecycle(false)

    val options = buildSet {
        add(GestureAction.NoAction::class)
        add(GestureAction.Notifications::class)
        add(GestureAction.QuickSettings::class)
        if (isAtLeastApiLevel(28)) add(GestureAction.ScreenLock::class)
        add(GestureAction.Recents::class)
        add(GestureAction.PowerMenu::class)
        add(GestureAction.Search::class)
        add(GestureAction.Widgets::class)
        add(GestureAction.Launch::class)
        add(GestureAction.TelosApp::class)
        add(GestureAction.WebAppsPanel::class)
        add(GestureAction.HomeScreenMenu::class)
    }

    val shortcutOptions by viewModel.shortcutOptions.collectAsStateWithLifecycle(emptyList())
    val widgetOptions by viewModel.widgetOptions.collectAsStateWithLifecycle(emptyList())
    val gestureActionPlugins by viewModel.gestureActionPlugins.collectAsStateWithLifecycle(emptyList())

    val optionsWithFeed =
        if (FeatureFlags.feed) {
            options + GestureAction.Feed::class
        } else options


    val context = LocalContext.current
    val telosNavigation by viewModel.telosNavigation.collectAsStateWithLifecycle(false)
    val telosRecents by viewModel.telosRecents.collectAsStateWithLifecycle(false)
    PreferenceScreen(title = stringResource(I18nR.string.preference_screen_gestures)) {
        item {
            Text(
                text = stringResource(I18nR.string.gesture_hints_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.preference_category_telos_navigation)) {
                GuardedPreference(
                    locked = hasPermission == false,
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_telos_navigation),
                        summary = stringResource(I18nR.string.preference_telos_navigation_summary),
                        value = telosNavigation,
                        onValueChanged = viewModel::setTelosNavigation,
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_telos_recents),
                        summary = stringResource(I18nR.string.preference_telos_recents_summary),
                        value = telosRecents,
                        onValueChanged = viewModel::setTelosRecents,
                    )
                }
            }
        }
        item {
            PreferenceCategory {
                val swipeDown by viewModel.swipeDown.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(swipeDown),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_swipe_down),
                        icon = BaseR.drawable.swipe_down_alt_24px,
                        value = swipeDown,
                        onValueChanged = viewModel::setSwipeDown,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val swipeLeft by viewModel.swipeLeft.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(swipeLeft),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_swipe_left),
                        icon = BaseR.drawable.swipe_left_alt_24px,
                        value = swipeLeft,
                        onValueChanged = viewModel::setSwipeLeft,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val swipeRight by viewModel.swipeRight.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(swipeRight),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_swipe_right),
                        icon = BaseR.drawable.swipe_right_alt_24px,
                        value = swipeRight,
                        onValueChanged = viewModel::setSwipeRight,
                        options = optionsWithFeed,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val swipeUp by viewModel.swipeUp.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(swipeUp),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_swipe_up),
                        icon = BaseR.drawable.swipe_up_alt_24px,
                        value = swipeUp,
                        onValueChanged = viewModel::setSwipeUp,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val doubleTap by viewModel.doubleTap.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(doubleTap),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_double_tap),
                        icon = BaseR.drawable.adjust_24px,
                        value = doubleTap,
                        onValueChanged = viewModel::setDoubleTap,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val longPress by viewModel.longPress.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(longPress),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_long_press),
                        icon = BaseR.drawable.circle_24px,
                        value = longPress,
                        onValueChanged = viewModel::setLongPress,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }
                val homeButton by viewModel.homeButton.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(homeButton),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_home_button),
                        icon = BaseR.drawable.home_24px,
                        value = homeButton,
                        onValueChanged = viewModel::setHomeButton,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val pinchIn by viewModel.pinchIn.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(pinchIn),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_pinch_in),
                        icon = BaseR.drawable.pinch_zoom_in_24px,
                        value = pinchIn,
                        onValueChanged = viewModel::setPinchIn,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val pinchOut by viewModel.pinchOut.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(pinchOut),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_pinch_out),
                        icon = BaseR.drawable.pinch_zoom_out_24px,
                        value = pinchOut,
                        onValueChanged = viewModel::setPinchOut,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val twoFingerSwipeUp by viewModel.twoFingerSwipeUp.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(twoFingerSwipeUp),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_two_finger_swipe_up),
                        icon = BaseR.drawable.swipe_vertical_24px,
                        value = twoFingerSwipeUp,
                        onValueChanged = viewModel::setTwoFingerSwipeUp,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }

                val twoFingerSwipeDown by viewModel.twoFingerSwipeDown.collectAsStateWithLifecycle(null)
                GuardedPreference(
                    locked = hasPermission == false && requiresAccessibilityService(twoFingerSwipeDown),
                    description = stringResource(I18nR.string.missing_permission_accessibility_gesture_settings),
                    onUnlock = { viewModel.requestPermission(context as AppCompatActivity) },
                    showRestrictedSettingsHint = hasAttemptedPermissionRequest,
                ) {
                    GesturePreference(
                        title = stringResource(I18nR.string.preference_gesture_two_finger_swipe_down),
                        icon = BaseR.drawable.swipe_vertical_24px,
                        value = twoFingerSwipeDown,
                        onValueChanged = viewModel::setTwoFingerSwipeDown,
                        options = options,
                        shortcutOptions = shortcutOptions,
                        widgetOptions = widgetOptions,
                        gestureActionPlugins = gestureActionPlugins,
                        getPluginActions = viewModel::getPluginActions,
                    )
                }
            }
        }
    }
}

fun requiresAccessibilityService(action: GestureAction?): Boolean {
    return when (action) {
        is GestureAction.ScreenLock,
        is GestureAction.Recents,
        is GestureAction.PowerMenu,
            -> true

        else -> false
    }
}
