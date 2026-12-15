package de.mm20.launcher2.ui.launcher.sheets

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.preferences.GestureAction
import de.mm20.launcher2.preferences.ui.GestureSettings
import de.mm20.launcher2.ui.launcher.scaffold.Gesture
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class FailedGestureSheetVM : ViewModel(), KoinComponent {
    private val permissionsManager: PermissionsManager by inject()
    private val gestureSettings: GestureSettings by inject()

    val hasAttemptedPermissionRequest = permissionsManager.hasAttemptedRequest(PermissionGroup.Accessibility)

    fun requestPermission(context: AppCompatActivity) {
        permissionsManager.requestPermission(context, PermissionGroup.Accessibility)
    }

    fun disableGesture(gesture: Gesture) {
        // INVARIANT: Every editable gesture can be turned off by its recovery sheet.
        val reset: (GestureAction) -> Unit = when (gesture) {
            Gesture.DoubleTap -> gestureSettings::setDoubleTap
            Gesture.LongPress -> gestureSettings::setLongPress
            Gesture.SwipeDown -> gestureSettings::setSwipeDown
            Gesture.SwipeLeft -> gestureSettings::setSwipeLeft
            Gesture.SwipeRight -> gestureSettings::setSwipeRight
            Gesture.SwipeUp -> gestureSettings::setSwipeUp
            Gesture.HomeButton -> gestureSettings::setHomeButton
            Gesture.PinchIn -> gestureSettings::setPinchIn
            Gesture.PinchOut -> gestureSettings::setPinchOut
            Gesture.TwoFingerSwipeUp -> gestureSettings::setTwoFingerSwipeUp
            Gesture.TwoFingerSwipeDown -> gestureSettings::setTwoFingerSwipeDown
            Gesture.TapSearchBar -> return // The search bar tap is not editable.
        }
        reset(GestureAction.NoAction)
    }
}
