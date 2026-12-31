package de.mm20.launcher2.ui.component.preferences

import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dragndrop.LazyDragAndDropColumn
import de.mm20.launcher2.ui.component.dragndrop.LazyDragAndDropListState
import de.mm20.launcher2.ui.component.frostedGlass
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.component.scaffold.LocalTelosChromeOwner
import de.mm20.launcher2.ui.component.scaffold.TelosAdaptiveTopBarRow
import de.mm20.launcher2.ui.component.scaffold.rememberCanShowTelosBackButton
import de.mm20.launcher2.ui.component.scaffold.rememberTelosNavigateBack
import de.mm20.launcher2.ui.component.virtualAppElevated
import de.mm20.launcher2.ui.component.virtualAppGlass
import de.mm20.launcher2.ui.component.virtualAppSettingsPane
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy

@Composable
fun PreferenceScreen(
    title: String,
    topBarActions: @Composable RowScope.() -> Unit = {},
    helpUrl: String? = null,
    onBack: (() -> Unit)? = null,
    lazyColumnState: LazyListState = rememberLazyListState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    PreferenceScreen(
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
            )
        },
        topBarActions = topBarActions,
        helpUrl = helpUrl,
        onBack = onBack,
        lazyColumnState = lazyColumnState,
        verticalArrangement = verticalArrangement,
        bottomBar = bottomBar,
        content = content,
    )
}

@Composable
fun PreferenceScreen(
    title: @Composable () -> Unit = {},
    topBarActions: @Composable RowScope.() -> Unit = {},
    helpUrl: String? = null,
    onBack: (() -> Unit)? = null,
    lazyColumnState: LazyListState = rememberLazyListState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val hasParentChrome = LocalTelosChromeOwner.current
    if (hasParentChrome) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gutter = AdaptiveLayoutPolicy.contentGutter(maxWidth.value).dp
            Column(Modifier.fillMaxSize()) {
                if (onBack != null) {
                    TelosAdaptiveTopBarRow(
                        title = null,
                        titleContent = title,
                        compactHeight = true,
                        showBackButton = true,
                        onBack = onBack,
                        actions = topBarActions,
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .imePadding(),
                    state = lazyColumnState,
                    content = content,
                    verticalArrangement = verticalArrangement,
                    contentPadding = PaddingValues(
                        top = 12.dp,
                        bottom = 12.dp,
                        start = gutter,
                        end = gutter,
                    ),
                )
                bottomBar()
            }
        }
        return
    }

    val blur = rememberVirtualAppBlur()
    val bar = virtualAppElevated()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHeight = AdaptiveLayoutPolicy.isCompactHeight(maxHeight.value)
        val gutter = AdaptiveLayoutPolicy.contentGutter(maxWidth.value).dp
        val direction = LocalLayoutDirection.current

        Scaffold(
            topBar = {
                PreferenceScreenTopBar(
                    modifier = Modifier
                        .virtualAppGlass(blur, bar)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            )
                        ),
                    title = title,
                    actions = topBarActions,
                    helpUrl = helpUrl,
                    onBack = onBack,
                    compactHeight = compactHeight,
                )
            },
            bottomBar = bottomBar,
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { insets ->
            CompositionLocalProvider(LocalTelosChromeOwner provides true) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(insets)
                        .imePadding()
                        .frostedGlass(
                            virtualAppSettingsPane(),
                            fallbackColor = MaterialTheme.colorScheme.surface,
                        ),
                    state = lazyColumnState,
                    content = content,
                    verticalArrangement = verticalArrangement,
                    contentPadding = PaddingValues(
                        top = insets.calculateTopPadding() + 12.dp,
                        bottom = insets.calculateBottomPadding() + 12.dp,
                        start = insets.calculateStartPadding(direction) + gutter,
                        end = insets.calculateEndPadding(direction) + gutter,
                    ),
                )
            }
        }
    }
}

@Composable
fun DragAndDropPreferenceScreen(
    title: @Composable () -> Unit = {},
    topBarActions: @Composable RowScope.() -> Unit = {},
    helpUrl: String? = null,
    lazyColumnState: LazyDragAndDropListState,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(1.dp),
    content: LazyListScope.() -> Unit,
) {
    val hasParentChrome = LocalTelosChromeOwner.current
    if (hasParentChrome) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gutter = AdaptiveLayoutPolicy.contentGutter(maxWidth.value).dp
            LazyDragAndDropColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                state = lazyColumnState,
                content = content,
                verticalArrangement = verticalArrangement,
                contentPadding = PaddingValues(
                    top = 12.dp,
                    bottom = 12.dp,
                    start = gutter,
                    end = gutter,
                ),
                bidirectionalDrag = false,
            )
        }
        return
    }

    val blur = rememberVirtualAppBlur()
    val bar = virtualAppElevated()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHeight = AdaptiveLayoutPolicy.isCompactHeight(maxHeight.value)
        val gutter = AdaptiveLayoutPolicy.contentGutter(maxWidth.value).dp
        val direction = LocalLayoutDirection.current

        Scaffold(
            topBar = {
                PreferenceScreenTopBar(
                    modifier = Modifier
                        .virtualAppGlass(blur, bar)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            )
                        ),
                    title = title,
                    actions = topBarActions,
                    helpUrl = helpUrl,
                    compactHeight = compactHeight,
                )
            },
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { insets ->
            CompositionLocalProvider(LocalTelosChromeOwner provides true) {
                LazyDragAndDropColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(insets)
                        .imePadding()
                        .frostedGlass(
                            virtualAppSettingsPane(),
                            fallbackColor = MaterialTheme.colorScheme.surface,
                        ),
                    state = lazyColumnState,
                    content = content,
                    verticalArrangement = verticalArrangement,
                    contentPadding = PaddingValues(
                        top = insets.calculateTopPadding() + 12.dp,
                        bottom = insets.calculateBottomPadding() + 12.dp,
                        start = insets.calculateStartPadding(direction) + gutter,
                        end = insets.calculateEndPadding(direction) + gutter,
                    ),
                    bidirectionalDrag = false,
                )
            }
        }
    }
}

@Composable
private fun PreferenceScreenTopBar(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    helpUrl: String? = null,
    onBack: (() -> Unit)? = null,
    compactHeight: Boolean = false,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val showBack = onBack != null || rememberCanShowTelosBackButton()
    val resolvedOnBack = onBack ?: rememberTelosNavigateBack()

    Column(modifier = modifier.fillMaxWidth()) {
        TelosAdaptiveTopBarRow(
            title = null,
            titleContent = title,
            compactHeight = compactHeight,
            showBackButton = showBack,
            onBack = resolvedOnBack,
            actions = {
                if (helpUrl != null) {
                    IconButton(
                        onClick = {
                            CustomTabsIntent.Builder()
                                .setDefaultColorSchemeParams(
                                    CustomTabColorSchemeParams.Builder()
                                        .setToolbarColor(colorScheme.primaryContainer.toArgb())
                                        .setSecondaryToolbarColor(colorScheme.secondaryContainer.toArgb())
                                        .build()
                                )
                                .build()
                                .launchUrl(context, helpUrl.toUri())
                        }
                    ) {
                        Icon(
                            painter = painterResource(BaseR.drawable.help_24px),
                            contentDescription = stringResource(I18nR.string.help),
                        )
                    }
                }
                actions()
            },
        )
    }
}
