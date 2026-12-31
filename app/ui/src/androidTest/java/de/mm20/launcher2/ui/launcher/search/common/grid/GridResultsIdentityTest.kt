package de.mm20.launcher2.ui.launcher.search.common.grid

import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TransparentLayer
import de.mm20.launcher2.search.NullSerializer
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.ui.launcher.search.ListItemViewModel
import de.mm20.launcher2.ui.launcher.search.ListItemViewModelStore
import de.mm20.launcher2.ui.launcher.search.LocalListItemViewModelStore
import de.mm20.launcher2.ui.launcher.search.listItemViewModel
import org.junit.Rule
import org.junit.Test

// Exercise the same bounded, key-addressed state store as GridItem. Raw remember
// is composition-local: keeping a detached movable composition alive to preserve
// it previously caused a drawer crash when a lazy row was deactivated.
class GridIdentityTestViewModel : ListItemViewModel() {
    val count = mutableIntStateOf(0)
}

class GridResultsIdentityTest {
    @get:Rule val compose = createComposeRule()

    private data class Item(override val key: String) : SavableSearchable {
        override val label get() = key
        override val preferDetailsOverLaunch = false
        override val domain = "test"
        override fun overrideLabel(label: String) = copy(key = label)
        override fun launch(context: Context, options: Bundle?) = true
        override fun getPlaceholderIcon(context: Context) = StaticLauncherIcon(TransparentLayer, TransparentLayer)
        override fun getSerializer() = NullSerializer()
    }

    @Test fun addingAndReorderingItemsKeepsStateForItemsInTheSameRow() {
        val items = mutableStateOf(listOf(Item("A"), Item("B")))
        val store = ListItemViewModelStore()
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalListItemViewModelStore provides store) {
                    LazyColumn {
                        GridResults(key = "apps", items = items.value, columns = 3, itemContent = { item ->
                            val model = listItemViewModel<GridIdentityTestViewModel>(key = "search-${item.key}")
                            TextButton(onClick = { model.count.intValue++ }) { Text("${item.key}:${model.count.intValue}") }
                        })
                    }
                }
            }
        }
        compose.onNodeWithText("A:0").performClick()
        compose.onNodeWithText("B:0").performClick()
        compose.onNodeWithText("A:1").assertIsDisplayed()
        compose.onNodeWithText("B:1").assertIsDisplayed()
        compose.runOnIdle { items.value = listOf(Item("B"), Item("A"), Item("C"), Item("C")) }
        compose.onNodeWithText("A:1").assertIsDisplayed()
        compose.onNodeWithText("B:1").assertIsDisplayed()
        compose.onNodeWithText("C:0").assertIsDisplayed()
        compose.onAllNodesWithText("C:0").assertCountEquals(1)
    }

    @Test fun movingAcrossRowsKeepsItemState() {
        val items = mutableStateOf(listOf(Item("A"), Item("B"), Item("C"), Item("D")))
        val store = ListItemViewModelStore()
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalListItemViewModelStore provides store) {
                    LazyColumn {
                        GridResults(key = "apps", items = items.value, columns = 2, itemContent = { item ->
                            val model = listItemViewModel<GridIdentityTestViewModel>(key = "search-${item.key}")
                            TextButton(onClick = { model.count.intValue++ }) { Text("${item.key}:${model.count.intValue}") }
                        })
                    }
                }
            }
        }
        compose.onNodeWithText("B:0").performClick()
        compose.onNodeWithText("B:1").assertIsDisplayed()
        compose.runOnIdle { items.value = listOf(Item("A"), Item("C"), Item("D"), Item("B")) }
        compose.onNodeWithText("B:1").assertIsDisplayed()
    }
}
