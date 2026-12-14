package de.mm20.launcher2.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DragSelectionGestureTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longPressSelectsTheVisibleRowAfterLeadingPadding() {
        val keys = listOf("a", "b", "c")
        val selected = mutableStateOf(emptySet<String>())
        compose.setContent {
            val state = rememberLazyListState()
            LazyColumn(
                Modifier.height(240.dp).testTag("padded-list").dragSelectList(state, keys) { selected.value += it },
                state = state,
                contentPadding = PaddingValues(top = 56.dp),
            ) {
                items(keys, key = { it }) { item ->
                    Box(Modifier.fillMaxWidth().height(48.dp).clickable { }) { Text(item) }
                }
            }
        }
        compose.onNodeWithTag("padded-list").performTouchInput {
            longClick(Offset(center.x, height / 3f))
        }
        compose.runOnIdle { assertEquals(setOf("a"), selected.value) }
    }

    @Test fun longPressSelectsTheVisibleGridCellAfterHorizontalPadding() {
        val keys = listOf("a", "b")
        val selected = mutableStateOf(emptySet<String>())
        compose.setContent {
            val state = rememberLazyGridState()
            val padding = PaddingValues(start = 32.dp, top = 24.dp)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.width(160.dp).height(120.dp).testTag("padded-grid")
                    .dragSelectGrid(state, keys, padding) { selected.value += it },
                state = state,
                contentPadding = padding,
            ) {
                gridItems(keys, key = { it }) { item ->
                    Box(Modifier.fillMaxWidth().height(64.dp).clickable { }) { Text(item) }
                }
            }
        }
        compose.onNodeWithTag("padded-grid").performTouchInput {
            longClick(Offset(width / 2f, height / 3f))
        }
        compose.runOnIdle { assertEquals(setOf("a"), selected.value) }
    }

    @Test fun longPressAndDragSelectsCrossedRows() {
        val keys = listOf("a", "b", "c", "d", "e")
        val selected = mutableStateOf(emptySet<String>())
        compose.setContent {
            val state = rememberLazyListState()
            LazyColumn(Modifier.height(240.dp).testTag("list").dragSelectList(state, keys) { selected.value += it }, state = state) {
                items(keys, key = { it }) { item ->
                    Box(Modifier.fillMaxWidth().height(48.dp).clickable { }) { Text(item) }
                }
            }
        }
        compose.onNodeWithTag("list").performTouchInput {
            down(Offset(center.x, height * 0.10f))
            advanceEventTime(700)
            moveTo(Offset(center.x, height * 0.70f))
            up()
        }
        compose.runOnIdle { assertTrue(selected.value.containsAll(listOf("a", "b", "c", "d"))) }
    }

    @Test fun longPressAndDragSelectsCrossedHorizontalItems() {
        val keys = listOf("a", "b", "c", "d", "e")
        val selected = mutableStateOf(emptySet<String>())
        compose.setContent {
            val state = rememberLazyListState()
            LazyRow(Modifier.width(240.dp).height(48.dp).testTag("row").dragSelectList(state, keys) { selected.value += it }, state = state) {
                items(keys, key = { it }) { item ->
                    Box(Modifier.width(48.dp).fillMaxHeight().clickable { }) { Text(item) }
                }
            }
        }
        compose.onNodeWithTag("row").performTouchInput {
            down(Offset(width * 0.10f, center.y))
            advanceEventTime(700)
            moveTo(Offset(width * 0.70f, center.y))
            up()
        }
        compose.runOnIdle { assertTrue(selected.value.containsAll(listOf("a", "b", "c", "d"))) }
    }
}
