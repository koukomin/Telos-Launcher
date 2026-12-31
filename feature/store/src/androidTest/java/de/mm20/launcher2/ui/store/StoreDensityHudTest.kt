package de.mm20.launcher2.ui.store

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StoreDensityHudTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactToggleChangesDensityWithoutChangingTheFilter() {
        val compact = mutableStateOf(false)
        var selectedFilter = StoreFilter.All
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val label = context.getString(I18nR.string.hf_files_list_view) + " · " + context.getString(I18nR.string.desktop_theme_density_compact)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(240.dp)) { StoreCommandHud(
                    query = "", onQuery = {}, filter = StoreFilter.All, updateCount = 0,
                    onFilter = { selectedFilter = it }, onUpdateAll = {},
                    compactList = compact.value, onCompactListChange = { compact.value = it },
                ) }
            }
        }
        compose.onNodeWithContentDescription(label).performScrollTo().assertIsNotSelected().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(StoreFilter.All, selectedFilter) }
        compose.onNodeWithContentDescription(label).performClick().assertIsNotSelected()
    }
}
