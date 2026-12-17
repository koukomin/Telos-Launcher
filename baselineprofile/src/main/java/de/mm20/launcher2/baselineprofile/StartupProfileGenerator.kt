package de.mm20.launcher2.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

class StartupProfileGenerator {
    @get:Rule val baselineProfile = BaselineProfileRule()

    @Test fun startup() = baselineProfile.collect(
        packageName = "com.dimitris.telos.release",
        includeInStartupProfile = true,
    ) {
        startActivityAndWait()
    }
}
