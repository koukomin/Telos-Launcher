package de.mm20.launcher2.ui.fit

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.room.Room
import de.mm20.launcher2.database.fit.FitJournalDatabase
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FitOverviewNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun exerciseIsASelectableDestinationOnTheBottomBar() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val selected = mutableStateOf(FitTab.Dashboard)
        compose.setContent {
            MaterialTheme {
                FitNavigation(selected.value) { selected.value = it }
            }
        }
        compose.onNodeWithText(context.getString(I18nR.string.date_today)).assertIsSelected()
        val exercise = compose.onNodeWithText(context.getString(I18nR.string.fit_exercise))
        exercise.assertIsDisplayed().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(FitTab.Activity, selected.value) }
    }

    @Test fun activityGoalRejectsOutOfRangeInputAndSavesAValidTarget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var goal: Int? = null
        compose.setContent { MaterialTheme { FitStepGoalDialog(10_000, {}, { goal = it }) } }
        val field = compose.onNode(hasSetTextAction())
        val save = compose.onNodeWithText(context.getString(I18nR.string.save))
        field.performTextReplacement("499")
        save.assertIsNotEnabled()
        field.performTextReplacement("7500")
        save.performClick()
        compose.runOnIdle { assertEquals(7500, goal) }
    }

    @Test fun coachShowsCalculatedSessionAndKeepsZeroBaselineUnstartable() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = target.getSharedPreferences("fit_coach_ui_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val db = Room.inMemoryDatabaseBuilder(target, FitJournalDatabase::class.java).build()
        val repository = FitJournalRepository(db, prefs)
        try {
            val visible = mutableStateOf(true)
            compose.setContent {
                val parent = LocalContext.current
                val isolated = object : ContextWrapper(parent) {
                    override fun getApplicationContext(): Context = this
                    override fun getSharedPreferences(name: String, mode: Int) = prefs
                }
                CompositionLocalProvider(LocalContext provides isolated) {
                    MaterialTheme {
                        if (visible.value) FitStrengthCoach(repository, { visible.value = false }, {})
                    }
                }
            }
            val list = compose.onNode(hasScrollAction())
            list.performScrollToIndex(2)
            val baseline = compose.onNode(hasSetTextAction())
            baseline.performTextReplacement("12")
            list.performScrollToIndex(3)
            compose.onNodeWithText("4 × 6 = 24", substring = true).assertExists()
            list.performScrollToIndex(2)
            baseline.performTextReplacement("0")
            compose.onNodeWithText("4 × 6 = 24", substring = true).assertDoesNotExist()
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
        } finally {
            db.close()
            prefs.edit().clear().commit()
        }
    }

}
