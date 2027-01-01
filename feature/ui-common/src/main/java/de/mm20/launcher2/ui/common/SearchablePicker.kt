package de.mm20.launcher2.ui.common
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.ktx.animateShapeAsState
import de.mm20.launcher2.ui.ktx.toPixels

@Composable
fun SearchablePicker(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    value: SavableSearchable?,
    applicationsOnly: Boolean = false,
    onValueChanged: (SavableSearchable?) -> Unit,
) {
    // Each sheet owns its search and cancels it on dismissal, including with an activity owner.
    val store = remember { androidx.lifecycle.ViewModelStore() }
    val owner = remember(store) {
        object : androidx.lifecycle.ViewModelStoreOwner {
            override val viewModelStore = store
        }
    }
    androidx.compose.runtime.DisposableEffect(store) {
        onDispose { store.clear() }
    }
    val viewModel: SearchablePickerVM = viewModel(viewModelStoreOwner = owner)
    androidx.compose.runtime.LaunchedEffect(viewModel, applicationsOnly) {
        viewModel.startSession(applicationsOnly)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        stickyHeader {
            PickerSearchHeader(viewModel.searchQuery) { viewModel.onSearchQueryChanged(it) }
        }
        if (viewModel.items.isEmpty() && viewModel.searchQuery.isNotBlank()) {
            item {
                Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    de.mm20.launcher2.ui.component.SearchEmptyState(query = viewModel.searchQuery.trim())
                }
            }
        }
        itemsIndexed(viewModel.items) { i, it ->
            val iconSize = 32.dp.toPixels()
            val icon by remember(it.key) {
                viewModel.getIcon(
                    it,
                    iconSize.toInt()
                )
            }.collectAsStateWithLifecycle(null)

            val badge by remember(it.key) {
                viewModel.getBadge(it)
            }.collectAsStateWithLifecycle(null)


            val selected = it.key == value?.key

            val transition = updateTransition(selected)
            val background by transition.animateColor {
                if (it) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceBright
            }
            val foreground by transition.animateColor {
                if (it) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurface
            }

            val md = MaterialTheme.shapes.medium
            val xs = MaterialTheme.shapes.extraSmall

            val shape by animateShapeAsState(
                if (selected || viewModel.items.size == 1) md
                else when (i) {
                    0 -> md.copy(bottomStart = xs.bottomStart, bottomEnd = xs.bottomEnd)
                    viewModel.items.lastIndex -> md.copy(topStart = xs.topStart, topEnd = xs.topEnd)
                    else -> xs
                }
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { this.selected = selected },
                shape = shape,
                color = background,
                contentColor = foreground,
                onClick = { onValueChanged(it) }) {
                Row(
                    modifier = Modifier
                        .padding(
                            start = 8.dp,
                            end = if (selected) 8.dp else 16.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShapedLauncherIcon(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        icon = { icon },
                        badge = { badge },
                        frozen = (it as? de.mm20.launcher2.search.Application)?.isSuspended == true,
                        size = 36.dp,
                    )
                    Text(
                        text = it.label,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp, top = 16.dp, bottom = 16.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (selected) {
                        Icon(
                            painterResource(BaseR.drawable.check_24px),
                            contentDescription = null,
                            modifier = Modifier.padding(16.dp),
                            tint = foreground,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerSearchHeader(query: String, onQueryChange: (String) -> Unit) {
    val colorSurface = MaterialTheme.colorScheme.surfaceContainerLow
    DockedSearchBar(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.5f to colorSurface,
                        0.5f to colorSurface.copy(alpha = 0f),
                    )
                )
            }
            .padding(bottom = 16.dp),
        expanded = false,
        onExpandedChange = {},
        inputField = {
            SearchBarDefaults.InputField(
                leadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.search_24px),
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            modifier = Modifier.offset(16.dp),
                            onClick = { onQueryChange("") },
                        ) {
                            Icon(painterResource(BaseR.drawable.close_24px), stringResource(I18nR.string.action_clear))
                        }
                    }
                },
                onSearch = {},
                expanded = false,
                onExpandedChange = {},
                query = query,
                onQueryChange = onQueryChange,
                placeholder = {
                    Text(stringResource(I18nR.string.search_bar_placeholder))
                },
            )
        }
    ) {
    }
}
