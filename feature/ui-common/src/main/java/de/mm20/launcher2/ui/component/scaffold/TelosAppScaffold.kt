package de.mm20.launcher2.ui.component.scaffold

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle
import de.mm20.launcher2.ui.component.ProvidePerAppFontScale
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.component.virtualAppElevated
import de.mm20.launcher2.ui.component.virtualAppGlass
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.theme.LocalTelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.style.LocalTelosTheme
import de.mm20.launcher2.ui.theme.style.TelosGlassScope

/**
 * Canonical shell for Telos Virtual Apps, hubs, and sub-screens. Chrome is
 * token-driven ([LocalTelosTheme]): neon accent, dot-matrix uppercase subtitle
 * and the cyber title rail exist only in LegacyNeon; other styles use the
 * theme primary accent and plain typography. The top bar is glass only when
 * the style's glass scope covers chrome and the host surface is not Opaque.
 *
 * - Eliminates duplicate headers, duplicate blurred glass layers, and duplicate/phantom Back
 *   buttons automatically via [LocalTelosChromeOwner] and [LocalTelosEmbeddedLauncherPage].
 * - Adapts top bar height and line clamping to short landscape (`height < 480.dp`) as well as
 *   small (`0.85x`) through large (`2.0x`) system and per-app font scales without clipping text.
 */
@Composable
fun TelosAppScaffold(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    titleContent: (@Composable () -> Unit)? = null,
    // Null = token accent: NeonCyan in LegacyNeon, MaterialTheme primary otherwise.
    accentColor: Color? = null,
    appKey: String? = null,
    showTopBar: Boolean = title != null || titleContent != null,
    showBackButton: Boolean? = null,
    onBack: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    subHeader: (@Composable () -> Unit)? = null,
    embeddedHeader: (@Composable () -> Unit)? = null,
    navigationRail: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    containerColor: Color = Color.Transparent,
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    content: @Composable (PaddingValues) -> Unit,
) {
    val hasParentChrome = LocalTelosChromeOwner.current
    if (hasParentChrome) {
        Column(modifier = modifier.fillMaxSize()) {
            if (embeddedHeader != null) {
                embeddedHeader()
            } else if (subHeader != null) {
                subHeader()
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content(PaddingValues(0.dp))
            }
            bottomBar()
        }
        return
    }

    val resolvedShowBack = showBackButton ?: rememberCanShowTelosBackButton()
    val resolvedOnBack = onBack ?: rememberTelosNavigateBack()

    ProvidePerAppFontScale(appKey) {
        VirtualAppWindow {
            BoxWithConstraints(
                modifier = modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.key == Key.Escape && resolvedShowBack -> {
                                resolvedOnBack()
                                true
                            }
                            event.isAltPressed && event.key == Key.DirectionLeft && resolvedShowBack -> {
                                resolvedOnBack()
                                true
                            }
                            event.isCtrlPressed && event.key == Key.Comma && onOpenSettings != null -> {
                                onOpenSettings()
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                val compactHeight = AdaptiveLayoutPolicy.isCompactHeight(maxHeight.value)
                val showRail = navigationRail != null && maxWidth >= 600.dp
                val blur = rememberVirtualAppBlur()
                val barColor = virtualAppElevated()
                val glassTokens = LocalTelosTheme.current.glass
                val glassChrome = glassTokens.enabled &&
                    glassTokens.scope == TelosGlassScope.Chrome &&
                    LocalTelosAppSurface.current != TelosAppSurface.Opaque

                Scaffold(
                    containerColor = containerColor,
                    contentWindowInsets = contentWindowInsets,
                    topBar = {
                        if (showTopBar || subHeader != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (glassChrome) Modifier.virtualAppGlass(blur, barColor)
                                        else Modifier.background(barColor)
                                    )
                                    .windowInsetsPadding(
                                        contentWindowInsets.only(
                                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                                        )
                                    )
                            ) {
                                if (showTopBar) {
                                    TelosAdaptiveTopBarRow(
                                        title = title,
                                        subtitle = if (compactHeight) null else subtitle,
                                        titleContent = titleContent,
                                        accentColor = accentColor,
                                        compactHeight = compactHeight,
                                        showBackButton = resolvedShowBack,
                                        onBack = resolvedOnBack,
                                        onOpenSettings = onOpenSettings,
                                        actions = actions,
                                    )
                                }
                                if (subHeader != null) {
                                    subHeader()
                                }
                            }
                        }
                    },
                    bottomBar = { if (!showRail) bottomBar() },
                    floatingActionButton = floatingActionButton,
                    snackbarHost = snackbarHost,
                ) { innerPadding ->
                    CompositionLocalProvider(LocalTelosChromeOwner provides true) {
                        if (showRail) {
                            Row(
                                Modifier
                                    .fillMaxSize()
                                    .consumeWindowInsets(innerPadding)
                            ) {
                                Box(
                                    Modifier
                                        .padding(
                                            top = innerPadding.calculateTopPadding(),
                                            bottom = innerPadding.calculateBottomPadding(),
                                        )
                                ) {
                                    navigationRail()
                                }
                                Box(Modifier.weight(1f).fillMaxSize()) {
                                    content(innerPadding)
                                }
                            }
                        } else {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .consumeWindowInsets(innerPadding)
                            ) {
                                content(innerPadding)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelosAdaptiveTopBarRow(
    title: String?,
    subtitle: String? = null,
    titleContent: (@Composable () -> Unit)? = null,
    accentColor: Color? = null,
    compactHeight: Boolean = false,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val legacyNeon = LocalTelosTheme.current.style == TelosThemeStyle.LegacyNeon
    val resolvedAccent = accentColor
        ?: if (legacyNeon) TelosCyber.NeonCyan else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (compactHeight) 44.dp else 48.dp)
            .padding(
                start = if (showBackButton) 4.dp else 12.dp,
                end = 4.dp,
                top = 2.dp,
                bottom = 2.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBackButton) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(BaseR.drawable.arrow_back_24px),
                    contentDescription = stringResource(I18nR.string.menu_back),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (titleContent != null) {
                if (legacyNeon) TelosCyberHeading { titleContent() } else titleContent()
            } else if (title != null) {
                val titleColumn: @Composable () -> Unit = {
                    Column {
                        Text(
                            text = title,
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = LocalContentColor.current,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            if (legacyNeon) {
                                val badgeBg = MaterialTheme.colorScheme.surfaceContainerHigh
                                TelosDotMatrixText(
                                    text = subtitle.uppercase(),
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    letterSpacing = 0.75.sp,
                                    color = readableTechTextColor(
                                        badgeBg,
                                        resolvedAccent,
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            } else {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (legacyNeon) TelosCyberHeading { titleColumn() } else titleColumn()
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            actions()
            if (onOpenSettings != null) {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        painter = painterResource(BaseR.drawable.settings_24px),
                        contentDescription = stringResource(I18nR.string.hc_settings),
                    )
                }
            }
        }
    }
}
