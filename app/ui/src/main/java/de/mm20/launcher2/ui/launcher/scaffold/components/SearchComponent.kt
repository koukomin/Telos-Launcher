package de.mm20.launcher2.ui.launcher.scaffold.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.apps.FavoriteMediaDrawerPage
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.material3.MaterialTheme
import de.mm20.launcher2.ui.component.frostedGlass
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.preferences.ui.GridSettings
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.search.SearchFilters
import de.mm20.launcher2.ui.launcher.scaffold.Gesture
import de.mm20.launcher2.ui.launcher.scaffold.LauncherScaffoldState
import de.mm20.launcher2.ui.launcher.search.SearchColumn
import de.mm20.launcher2.ui.launcher.search.SearchVM
import de.mm20.launcher2.ui.locals.LocalGridSettings
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import de.mm20.launcher2.ui.performance.LocalDrawerFrameMonitor

internal class SearchComponent(
    private val reverse: Boolean = false,
    private val openKeyboard: Boolean = true,
    private val showMediaPage: Boolean = false,
) : ScaffoldComponent(), KoinComponent {

    private val uiSettings: UiSettings by inject()
    private val lazyListState = LazyListState()

    override val isAtTop: State<Boolean?> = derivedStateOf {
        reverse && !lazyListState.canScrollForward || !reverse && !lazyListState.canScrollBackward
    }

    override val isAtBottom: State<Boolean?> = derivedStateOf {
        !reverse && !lazyListState.canScrollForward || reverse && !lazyListState.canScrollBackward
    }

    override val reverseScrolling: Boolean = reverse

    override val hasIme: Boolean = true

    @Composable
    override fun Component(
        modifier: Modifier,
        insets: PaddingValues,
        state: LauncherScaffoldState
    ) {
        val gridSettings by uiSettings.drawerGridSettings.collectAsState(GridSettings())
        val drawerFullWidth by uiSettings.drawerFullWidth.collectAsState(true)
        val drawerBackgroundEnabled by uiSettings.drawerBackgroundEnabled.collectAsState(true)
        val drawerBackgroundColor by uiSettings.drawerBackgroundColor.collectAsState(null)
        val drawerBackgroundOpacity by uiSettings.drawerBackgroundOpacity.collectAsState(0.35f)
        val rememberScrollPosition by uiSettings.rememberScrollPosition.collectAsState(false)

        val searchVM = viewModel<SearchVM>()
        val frameMonitor = LocalDrawerFrameMonitor.current
        val scrollToken = remember(frameMonitor) { Any() }
        LaunchedEffect(frameMonitor, lazyListState, scrollToken) {
            snapshotFlow { lazyListState.isScrollInProgress }.distinctUntilChanged().collect {
                frameMonitor?.setScrolling(scrollToken, it)
            }
        }
        DisposableEffect(frameMonitor, scrollToken) {
            onDispose { frameMonitor?.setScrolling(scrollToken, false) }
        }

        SideEffect(isActive) {
            if (!isActive) {
                searchVM.reset()
                if (!rememberScrollPosition) {
                    lazyListState.requestScrollToItem(0, 0)
                }
            }
        }

        SideEffect(searchVM.searchQuery.value, searchVM.filters.value) {
            if (searchVM.searchQuery.value.isNotEmpty() || !rememberScrollPosition) {
                lazyListState.requestScrollToItem(0, 0)
            }
        }


        val scrollConnection = remember(state) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    searchVM.bestMatch.value = null
                    state.isSearchBarFocused = false
                    state.onComponentScroll(
                        if (reverse) consumed.y else -consumed.y,
                    )
                    return super.onPostScroll(consumed, available, source)
                }
            }
        }

        BoxWithConstraints(
                modifier = if (drawerBackgroundEnabled) {
                    val color = drawerBackgroundColor?.let { androidx.compose.ui.graphics.Color(it) }
                        ?: if (de.mm20.launcher2.ui.locals.LocalDarkTheme.current) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White
                    modifier.frostedGlass(color.copy(alpha = drawerBackgroundOpacity.coerceIn(0f, 1f)))
                } else modifier,
                contentAlignment = Alignment.Center
            ) {
                val availableWidth = if (drawerFullWidth) maxWidth else minOf(maxWidth, 916.dp)
                val fontScale = LocalDensity.current.fontScale
                val layoutDirection = LocalLayoutDirection.current
                val showFilters by searchVM.showFilters
                val usableWidth = (availableWidth - 16.dp - insets.calculateStartPadding(layoutDirection) - insets.calculateEndPadding(layoutDirection)).value.coerceAtLeast(0f)
                val usableHeight = (maxHeight - insets.calculateTopPadding() - insets.calculateBottomPadding()).value.coerceAtLeast(0f)
                val twoPane = showFilters && AdaptiveLayoutPolicy.sideBySide(usableWidth, usableHeight, fontScale)
                val resultWidth = if (twoPane) (usableWidth - AdaptiveLayoutPolicy.Gap) / 2f else usableWidth
                val effectiveGrid = gridSettings.copy(columnCount = AdaptiveLayoutPolicy.drawerColumns(
                    resultWidth, gridSettings.iconSize.toFloat(), fontScale,
                    gridSettings.columnCount, gridSettings.adaptiveColumns,
                ))
                CompositionLocalProvider(LocalGridSettings provides effectiveGrid) {
                    val searchContent: @Composable (Modifier, PaddingValues) -> Unit = { contentModifier, contentInsets ->
                        SearchColumn(
                            modifier = contentModifier.nestedScroll(scrollConnection),
                            paddingValues = contentInsets,
                            state = lazyListState,
                            reverse = reverse,
                            userScrollEnabled = !state.isDragged,
                            onHideKeyboard = { state.isSearchBarFocused = false },
                        )
                    }
                    val contentModifier = Modifier
                        .widthIn(max = if (drawerFullWidth) androidx.compose.ui.unit.Dp.Infinity else 916.dp)
                        .fillMaxWidth().fillMaxHeight()
                    if (!showMediaPage) {
                        searchContent(contentModifier, insets)
                    } else {
                        DrawerMediaPager(
                            modifier = contentModifier,
                            query = searchVM.searchQuery.value,
                            filters = searchVM.filters.value,
                            isActive = isActive,
                            searchFocused = state.isSearchBarFocused,
                            clearSearchFocus = { state.isSearchBarFocused = false },
                            openMediaSignal = searchVM.openMediaPageSignal.intValue,
                            searchContent = { searchContent(Modifier.fillMaxSize(), insets) },
                            mediaContent = { onBack ->
                                FavoriteMediaDrawerPage(
                                    modifier = Modifier.fillMaxSize().padding(insets),
                                    onBackToDrawer = onBack,
                                )
                            },
                        )
                    }
            }
        }
    }

    override suspend fun onDismiss(state: LauncherScaffoldState) {
        super.onDismiss(state)
        val rememberScrollPosition = uiSettings.rememberScrollPosition.first()
        if (!rememberScrollPosition) {
            lazyListState.scrollToItem(0, 0)
        }
    }

    override fun onPreActivate(state: LauncherScaffoldState) {
        super.onPreActivate(state)
        // Swipe-down is a "peek at search" gesture, not a deliberate tap into the text field -
        // opening the keyboard immediately on every swipe down is intrusive, and the user can
        // still tap the search bar explicitly to focus it (that path is unaffected, see
        // LauncherScaffold's onFocusChange handling).
        if (openKeyboard && state.currentGesture != Gesture.SwipeDown) {
            state.isSearchBarFocused = true
        }
    }

    override fun onPreDismiss(state: LauncherScaffoldState) {
        super.onPreDismiss(state)
        state.isSearchBarFocused = false
    }
}

// INVARIANT: The launcher drawer must stay free of a visible "Media · Favorites" tab bar;
// swiping left reveals Favorite Media directly, while Back, swiping right, the page-1 back
// button, SearchBarMenu overflow, and TalkBack customActions preserve full accessibility.
@Composable
internal fun DrawerMediaPager(
    modifier: Modifier = Modifier,
    query: String,
    filters: SearchFilters,
    isActive: Boolean,
    searchFocused: Boolean,
    clearSearchFocus: () -> Unit,
    openMediaSignal: Int = 0,
    searchContent: @Composable () -> Unit,
    mediaContent: @Composable (onBackToDrawer: () -> Unit) -> Unit,
) {
    val pager = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val mediaLabel = stringResource(I18nR.string.telos_apps_tab_favorite_media)
    val searchLabel = stringResource(I18nR.string.hc_search)
    LaunchedEffect(query, filters) { if (pager.currentPage != 0) pager.scrollToPage(0) }
    LaunchedEffect(searchFocused) { if (searchFocused && pager.currentPage != 0) pager.scrollToPage(0) }
    LaunchedEffect(pager.currentPage) { if (pager.currentPage == 1) clearSearchFocus() }
    LaunchedEffect(isActive) { if (!isActive && pager.currentPage != 0) pager.scrollToPage(0) }
    LaunchedEffect(openMediaSignal) {
        if (openMediaSignal > 0 && pager.currentPage != 1) {
            clearSearchFocus()
            pager.animateScrollToPage(1)
        }
    }
    BackHandler(enabled = pager.currentPage != 0) { scope.launch { pager.animateScrollToPage(0) } }
    HorizontalPager(
        state = pager,
        modifier = modifier.semantics {
            customActions = if (pager.currentPage == 0) {
                listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction(mediaLabel) {
                        clearSearchFocus()
                        scope.launch { pager.animateScrollToPage(1) }
                        true
                    }
                )
            } else {
                listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction(searchLabel) {
                        scope.launch { pager.animateScrollToPage(0) }
                        true
                    }
                )
            }
        },
    ) { page ->
        if (page == 0) {
            searchContent()
        } else {
            mediaContent { scope.launch { pager.animateScrollToPage(0) } }
        }
    }
}
