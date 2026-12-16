package de.mm20.launcher2.ui.fit

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.database.fit.FitJournalDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FitAdaptiveTest {
    @get:Rule val compose = createComposeRule()

    @Test fun calorieCoverageAndResumeActionsRemainUsableWithLargeText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scale = mutableFloatStateOf(1f)
        var resumed = 0
        var discarded = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.floatValue)) {
                MaterialTheme {
                    Column {
                        FitCalorieUncertainty(1, 2)
                        FitWorkoutResumeCard("Squat", { resumed++ }, { discarded++ })
                    }
                }
            }
        }
        for (fontScale in listOf(1f, 2f)) {
            compose.runOnIdle { scale.floatValue = fontScale }
            compose.onNodeWithText(context.getString(I18nR.string.fit_reported_entries, 1, 2)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(I18nR.string.login_flow_continue)).assertIsDisplayed().performClick()
            compose.onNodeWithText(context.getString(I18nR.string.hc_delete)).assertIsDisplayed().performClick()
        }
        compose.runOnIdle {
            assertEquals(2, resumed)
            assertEquals(2, discarded)
        }
    }
    @Test fun labelDialogKeepsActionsAfterStateRestoration() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoration = StateRestorationTester(compose)
        val dismissed = mutableStateOf(false)
        restoration.setContent {
            MaterialTheme {
                FitLabelScanDialog(onDismiss = { dismissed.value = true }, onApply = {})
            }
        }
        val title = context.getString(I18nR.string.fit_scan_nutrition_label)
        val choose = context.getString(I18nR.string.fit_choose_label_photo)
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(choose).assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(choose).assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.hc_cancel)).performClick()
        compose.runOnIdle { assertEquals(true, dismissed.value) }
    }

    @Test fun workoutDraftCanResumeAfterStateRestoration() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedPrefs = target.getSharedPreferences("fit_ui_recovery_test", Context.MODE_PRIVATE)
        isolatedPrefs.edit().clear().commit()
        val isolatedApp = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = isolatedPrefs
        }
        val db = Room.inMemoryDatabaseBuilder(target, FitJournalDatabase::class.java).build()
        val repository = FitJournalRepository(db, isolatedPrefs)
        val routine = FitRoutine(title = "Strength", moves = listOf(FitRoutineMove("Squat", 1, 8, 40.0)))
        FitWorkoutDraftStore.save(isolatedApp, FitWorkoutDraft.start(routine, emptyList()))
        val visible = mutableStateOf(true)
        val restoration = StateRestorationTester(compose)
        try {
            restoration.setContent {
                val parentContext = LocalContext.current
                val local = remember(parentContext) {
                    object : ContextWrapper(parentContext) {
                        override fun getApplicationContext(): Context = this
                        override fun getSharedPreferences(name: String, mode: Int) = isolatedPrefs
                    }
                }
                CompositionLocalProvider(LocalContext provides local) {
                    MaterialTheme {
                        if (visible.value) FitWorkoutsDialog(repository) { visible.value = false }
                    }
                }
            }
            compose.onNodeWithText(target.getString(I18nR.string.login_flow_continue)).performClick()
            val fields = compose.onAllNodes(hasSetTextAction())
            fields[0].performTextClearance()
            fields[0].performTextInput("9")
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("9").assertIsDisplayed()
            compose.onNodeWithText(target.getString(I18nR.string.close)).performClick()
            compose.onNodeWithText(target.getString(I18nR.string.login_flow_continue)).performClick()
            compose.onNodeWithText("9").assertIsDisplayed()
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            db.close()
            isolatedPrefs.edit().clear().commit()
        }
    }

}
