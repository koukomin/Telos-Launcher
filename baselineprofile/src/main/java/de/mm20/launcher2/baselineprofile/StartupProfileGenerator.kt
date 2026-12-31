package de.mm20.launcher2.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

class StartupProfileGenerator {
    @get:Rule val baselineProfile = BaselineProfileRule()

    /**
     * Critical user journey for a launcher: cold start, open the app
     * drawer/search with a swipe up, scroll the results, then go back home.
     * Generating the profile itself needs a connected physical device:
     * `./gradlew :app:app:generateBaselineProfile`
     */
    @Test fun startup() = baselineProfile.collect(
        packageName = "com.dimitris.telos.release",
        includeInStartupProfile = true,
    ) {
        startActivityAndWait()
        device.waitForIdle()

        val width = device.displayWidth
        val height = device.displayHeight

        // Swipe up from the bottom edge to open the drawer / search.
        device.swipe(width / 2, height * 4 / 5, width / 2, height / 4, 12)
        device.waitForIdle()

        // Scroll the drawer so grid/list item composition is exercised.
        device.swipe(width / 2, height * 3 / 4, width / 2, height / 3, 12)
        device.waitForIdle()
        device.swipe(width / 2, height / 3, width / 2, height * 3 / 4, 12)
        device.waitForIdle()

        device.pressBack()
        device.waitForIdle()
        device.pressHome()
    }
}
