package de.mm20.launcher2.ui.launcher.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.search.SearchFilters
import de.mm20.launcher2.ui.launcher.search.filters.SearchFilters as FilterControls
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DrawerAdaptiveContentTest {
    @get:Rule val compose = createComposeRule()
    private val filters = mutableStateOf(SearchFilters())
    private val showFilters = mutableStateOf(true)
    private var targetPx = 0f

    private fun render(fontScale: Float) {
        compose.setContent {
            val base = LocalDensity.current
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Fit a 900x480dp window inside the test host without changing layout ratios.
                val scale = minOf(1f, maxWidth.value / 920f, maxHeight.value / 500f)
                val density = Density(base.density * scale, fontScale)
                targetPx = with(density) { 48.dp.roundToPx().toFloat() }
                CompositionLocalProvider(LocalDensity provides density) {
                    MaterialTheme {
                        Box(Modifier.size(900.dp, 480.dp)) {
                            DrawerAdaptiveContent(showFilters.value, false, PaddingValues(0.dp),
                                modifier = Modifier.fillMaxSize(),
                                filters = { FilterControls(filters.value, { filters.value = it }, it) },
                                results = { _, _ -> Text("Drawer result") },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test fun landscapeShowsUsableFiltersBesideResults() {
        render(1f)
        val online = InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.search_filter_online)
        val filter = compose.onNodeWithText(online).assertIsDisplayed()
        val result = compose.onNodeWithText("Drawer result").assertIsDisplayed()
        val bounds = filter.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected filter bounds ${bounds.width}x${bounds.height} >= ${targetPx}px",
            bounds.width >= targetPx && bounds.height >= targetPx
        )
        val resultBounds = result.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected filter right (${bounds.right}) < result left (${resultBounds.left})",
            bounds.right < resultBounds.left
        )
        filter.performClick().assertIsSelected()
    }

    @Test fun largeTextKeepsFiltersReachableAndResultsReturn() {
        render(2f)
        val online = InstrumentationRegistry.getInstrumentation().targetContext.getString(I18nR.string.search_filter_online)
        compose.onNodeWithText(online).assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithText("Drawer result").assertDoesNotExist()
        compose.runOnIdle { showFilters.value = false }
        compose.onNodeWithText("Drawer result").assertIsDisplayed()
    }
}
