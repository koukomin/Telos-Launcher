package de.mm20.launcher2.ui.launcher.search.common.grid

import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TransparentLayer
import de.mm20.launcher2.search.NullSerializer
import de.mm20.launcher2.search.SavableSearchable
import org.junit.Rule
import org.junit.Test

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
        compose.setContent {
            MaterialTheme {
                val movable = remember { GridMovableItems() }
                CompositionLocalProvider(LocalGridMovableItems provides movable) {
                LazyColumn {
                    GridResults(key = "apps", items = items.value, columns = 3, itemContent = { item ->
                        var count by remember { mutableIntStateOf(0) }
                        TextButton(onClick = { count++ }) { Text("${item.key}:$count") }
                    })
                }
                }
            }
        }
        compose.onNodeWithText("A:0").performClick()
        compose.onNodeWithText("B:0").performClick()
        compose.runOnIdle { items.value = listOf(Item("B"), Item("A"), Item("C")) }
        compose.onNodeWithText("A:1").assertIsDisplayed()
        compose.onNodeWithText("B:1").assertIsDisplayed()
        compose.onNodeWithText("C:0").assertIsDisplayed()
    }

    @Test fun movingAcrossRowsKeepsItemState() {
        val items = mutableStateOf(listOf(Item("A"), Item("B"), Item("C"), Item("D")))
        compose.setContent {
            MaterialTheme {
                val movable = remember { GridMovableItems() }
                CompositionLocalProvider(LocalGridMovableItems provides movable) {
                    LazyColumn {
                        GridResults(key = "apps", items = items.value, columns = 2, itemContent = { item ->
                            var count by remember { mutableIntStateOf(0) }
                            TextButton(onClick = { count++ }) { Text("${item.key}:$count") }
                        })
                    }
                }
            }
        }
        compose.onNodeWithText("B:0").performClick()
        compose.runOnIdle { items.value = listOf(Item("A"), Item("C"), Item("D"), Item("B")) }
        compose.onNodeWithText("B:1").assertIsDisplayed()
    }
}
