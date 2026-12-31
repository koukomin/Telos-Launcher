package de.mm20.launcher2.ui.launcher.search.common.grid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.ui.ktx.withCorners
import de.mm20.launcher2.ui.theme.transparency.transparency
import kotlin.math.ceil

fun <T : SavableSearchable> LazyListScope.GridResults(
    key: String,
    items: List<T>,
    itemContent: @Composable (T) -> Unit,
    before: @Composable (() -> Unit)? = null,
    after: @Composable (() -> Unit)? = null,
    columns: Int,
    reverse: Boolean = false,
) {
    @Suppress("NAME_SHADOWING")
    val columns = columns.coerceAtLeast(1)
    // Match ListResults: one visual entry per stable searchable identity.
    @Suppress("NAME_SHADOWING")
    val items = items.distinctBy { it.key }
    if (before != null) {
        item(
            key = "$key-before",
            contentType = { "$key-before" },
        ) {
            val isTop = !reverse || items.isEmpty() && after == null
            val isBottom = reverse || items.isEmpty() && after == null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (reverse && isTop) 8.dp else 0.dp,
                        bottom = if (!reverse && isBottom) 8.dp else 0.dp,
                    )
                    .background(
                        MaterialTheme.colorScheme.surface.copy(alpha = MaterialTheme.transparency.surface),
                        MaterialTheme.shapes.medium.withCorners(
                            topStart = isTop,
                            topEnd = isTop,
                            bottomEnd = isBottom,
                            bottomStart = isBottom,
                        )
                    )
            ) {
                before()
            }
        }
    }

    val rows = ceil(items.size / columns.toFloat()).toInt()
    items(
        rows,
        key = { row -> "$key-row-$row" },
        contentType = { key }
    ) {

        val isFirst = it == 0 && before == null
        val isLast = it == rows - 1 && after == null
        val isTopRow = if (reverse) it == rows - 1 else it == 0
        val isBottomRow = if (reverse) it == 0 else it == rows - 1
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = if (reverse && isLast) 8.dp else 0.dp,
                    bottom = if (!reverse && isLast) 8.dp else 0.dp,
                )
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = MaterialTheme.transparency.surface),
                    MaterialTheme.shapes.medium.withCorners(
                        topStart = isFirst && !reverse || isLast && reverse,
                        topEnd = isFirst && !reverse || isLast && reverse,
                        bottomEnd = isLast && !reverse || isFirst && reverse,
                        bottomStart = isLast && !reverse || isFirst && reverse,
                    )
                )
                .padding(
                    top = if (isTopRow) 8.dp else 0.dp,
                    bottom = if (isBottomRow) 8.dp else 0.dp,
                    start = if (columns == 1) 0.dp else 4.dp,
                    end = if (columns == 1) 0.dp else 4.dp,
                )
        ) {
            Row {
                for (i in 0 until columns) {
                    val item = items.getOrNull(it * columns + i)
                    if (item != null) {
                        androidx.compose.runtime.key(item.key) {
                            Box(modifier = Modifier.weight(1f)) {
                                // Do not wrap grid items in cached movableContent: a
                                // movable item that leaves the LazyColumn stays alive
                                // as a deactivated composition in the registry, and
                                // state updates (badge/icon flows, ripple/semantics
                                // changes) can then apply to its deactivated LayoutNode,
                                // crashing with "Apply is called on deactivated node"
                                // (seen in drawer search on Compose 1.12.1). Rendering
                                // directly keeps disposal/reuse inside the LazyColumn;
                                // item view models are cached separately.
                                itemContent(item)
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                }
            }
        }
    }

    if (after != null) {
        item(
            key = "$key-after",
            contentType = { "$key-after" },
        ) {
            val isTop = reverse || items.isEmpty() && before == null
            val isBottom = !reverse || items.isEmpty() && before == null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (reverse) 8.dp else 0.dp,
                        bottom = if (!reverse) 8.dp else 0.dp,
                    )
                    .background(
                        MaterialTheme.colorScheme.surface.copy(alpha = MaterialTheme.transparency.surface),
                        MaterialTheme.shapes.medium.withCorners(
                            topStart = isTop,
                            topEnd = isTop,
                            bottomEnd = isBottom,
                            bottomStart = isBottom,
                        )
                    )
            ) {
                after()
            }
        }
    }
}
