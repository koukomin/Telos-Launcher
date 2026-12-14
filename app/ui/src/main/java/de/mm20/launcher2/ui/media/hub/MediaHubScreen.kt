package de.mm20.launcher2.ui.media.hub
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import de.mm20.launcher2.comms.media.HeadsetPlayback
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import de.mm20.launcher2.ui.media.music.rememberArtworkTint
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import de.mm20.launcher2.ui.component.frostedGlass
import de.mm20.launcher2.ui.component.AdaptiveNavigationBar
import de.mm20.launcher2.ui.component.AdaptiveNavigationItem
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import coil.compose.AsyncImage
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.theme.transparency.transparency
import de.mm20.launcher2.ui.comms.RadioViewModel
import de.mm20.launcher2.ui.comms.radio.RadioDashboardScreen
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.media.LocalInMediaHub
import de.mm20.launcher2.ui.media.music.MusicScreen
import de.mm20.launcher2.ui.media.music.MusicViewModel
import de.mm20.launcher2.ui.media.tv.TvScreen
import de.mm20.launcher2.ui.media.tv.TvViewModel
import de.mm20.launcher2.ui.media.video.VideoScreen
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

/** Telos Media. [space] is music, radio, tv or video; empty = the space that was open last. */
@Serializable
data class MediaHubRoute(
    val space: String = "",
    val link: String? = null,
    val requestId: Long = 0L,
    val stremioDetailType: String? = null,
    val stremioDetailId: String? = null,
) : NavKey

private enum class MediaSpace(
    val id: String,
    val appKey: String,
    @DrawableRes val icon: Int,
    @StringRes val label: Int,
) {
    Music("music", "telos_music_app://music", BaseR.drawable.headphones_24px, I18nR.string.au9_mediahub_space_music),
    Radio("radio", "telos_radio_app://radio", BaseR.drawable.ic_glyph_radio, I18nR.string.au9_mediahub_space_radio),
    Video("video", "telos_video_app://video", BaseR.drawable.video_library_24px, I18nR.string.au9_mediahub_space_video),
    Tv("tv", "telos_tv_app://tv", BaseR.drawable.ic_glyph_tv, I18nR.string.au12_tvui_space_tv),
    YouTube("youtube", "telos_youtube_app://youtube", BaseR.drawable.ic_glyph_youtube, I18nR.string.telos_youtube_label),
    YouTubeMusic("youtube_music", "telos_youtube_music_app://youtube_music", BaseR.drawable.ic_glyph_youtube_music, I18nR.string.telos_youtube_music_label),
    Stremio("stremio", "telos_stremio_app://stremio", BaseR.drawable.ic_glyph_stremio, I18nR.string.au22_stremio_label),
}

private val MediaSpace.group: String get() = when (this) {
    MediaSpace.Music, MediaSpace.YouTubeMusic, MediaSpace.Radio -> "listen"
    MediaSpace.Video, MediaSpace.YouTube, MediaSpace.Stremio, MediaSpace.Tv -> "watch"
}
private val MediaSpace.groupLabel: Int get() = when (group) {
    "listen" -> I18nR.string.telos_media_listen
    "watch" -> I18nR.string.telos_media_watch
    else -> I18nR.string.telos_media_live
}

private val MediaSpace.accentColor: Color get() = when (this) {
    MediaSpace.Music -> TelosCyber.NeonCyan
    MediaSpace.Radio -> TelosCyber.NeonGreen
    MediaSpace.YouTubeMusic -> Color(0xFFFF1744)
    MediaSpace.Video -> TelosCyber.NeonMagenta
    MediaSpace.Tv -> TelosCyber.NeonOrange
    MediaSpace.YouTube -> Color(0xFFFF0000)
    MediaSpace.Stremio -> Color(0xFFD500F9)
}

/**
 * The unified media library. A single source toolbar hosts each screen's contextual actions;
 * source selection and ordering live in its menu, leaving the viewport for media.
 * Only the open source is composed, while view models and saveable navigation state survive switches.
 */
@Composable
fun MediaHubScreen(
    initialSpace: String = "",
    initialLink: String? = null,
    linkRequestId: Long = 0L,
    stremioDetailType: String? = null,
    stremioDetailId: String? = null,
) {
    val context = LocalContext.current
    val settings: CommsSettings = koinInject()
    val backStack = LocalBackStack.current

    // All four spaces are always offered: Telos Media is one app, and hiding the older Music or Radio entries
    // in the Store only removes their icons (they are hidden by default), never the space itself
    // order: the user's (long press and drag in the pill), spaces missing from it keep the default order
    val orderFlow = remember(settings) { settings.mediaHubOrder }
    val savedOrder by orderFlow.collectAsState(emptyList())
    val available: List<MediaSpace> = remember(savedOrder) {
        val byId = MediaSpace.entries.associateBy { it.id }
        val chosen = savedOrder.mapNotNull { byId[it] }.distinct()
        val rest = MediaSpace.entries.filter { it !in chosen }
        buildList<MediaSpace> {
            addAll(chosen)
            addAll(rest)
        }
    }

    val tabDispatcher = de.mm20.launcher2.ui.component.LocalVirtualTabBackDispatcher.current
    var space by rememberSaveable { mutableStateOf(initialSpace) }
    val tabHistory = de.mm20.launcher2.ui.component.rememberVirtualTabHistory(space) { space = it }
    // Deep links / search must apply a new space even when rememberSaveable already has a prior value.
    LaunchedEffect(initialSpace) {
        if (initialSpace.isNotBlank() && MediaSpace.entries.any { it.id == initialSpace }) {
            if (space != initialSpace) space = initialSpace
            return@LaunchedEffect
        }
        if (MediaSpace.entries.none { it.id == space }) {
            val saved = settings.mediaHubSpace.first()
            space = MediaSpace.entries.firstOrNull { it.id == saved }?.id ?: MediaSpace.Music.id
        }
    }
    val current = available.firstOrNull { it.id == space }
        ?: if (MediaSpace.entries.none { it.id == space }) null else available.getOrNull(0)
    val lockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps = lockVm.lockedVirtualApps.collectAsState().value ?: return
    val lockedTabs = lockVm.lockedVirtualAppTabs.collectAsState().value ?: return
    val selectedSpace = current ?: return
    var unlocks by remember(lockedApps, lockedTabs) { mutableStateOf(MediaUnlocks()) }
    val needsUnlock = mediaNeedsUnlock(lockedApps, lockedTabs, selectedSpace.id, unlocks)
    LaunchedEffect(current) { current?.let { settings.setMediaHubSpace(it.id) } }

    var listenSelection by rememberSaveable { mutableStateOf(MediaSpace.Music.id) }
    var watchSelection by rememberSaveable { mutableStateOf(MediaSpace.Video.id) }
    LaunchedEffect(current) { current?.let {
        if (it.group == "listen") listenSelection = it.id else watchSelection = it.id
    } }
    val groupSelections = remember(listenSelection, watchSelection) {
        mapOf("listen" to (MediaSpace.entries.firstOrNull { it.id == listenSelection } ?: MediaSpace.Music),
            "watch" to (MediaSpace.entries.firstOrNull { it.id == watchSelection } ?: MediaSpace.Video))
    }
    val groupSpaces = available.distinctBy { it.group }.map { groupSelections[it.group] ?: it }
    val railSpaces = remember(available) {
        available.filter { it.group == "listen" } + available.filter { it.group == "watch" }
    }
    val youtubeVm: de.mm20.launcher2.ui.media.youtube.YouTubeViewModel = viewModel()
    LaunchedEffect(current, needsUnlock) { if (!needsUnlock && (current == MediaSpace.YouTube || current == MediaSpace.YouTubeMusic)) youtubeVm.reconnect(context) }
    val musicVm: MusicViewModel = viewModel()
    val radioVm: RadioViewModel = viewModel()
    val tvVm: TvViewModel = viewModel()
    // the mini player follows the players also while their space is not open; pre-fetch feeds quietly in background
    LaunchedEffect(needsUnlock) {
        if (!needsUnlock) {
            runCatching { musicVm.connect(context) }
            runCatching { radioVm.initialize(context) }
            runCatching { youtubeVm.loadHome(context, music = true, refresh = false) }
            runCatching { youtubeVm.loadHome(context, music = false, refresh = false) }
        }
    }

    var openMusicPlayer by remember { mutableStateOf(false) }
    var musicNowPlayingOpen by remember { mutableStateOf(false) }
    val stateHolder = rememberSaveableStateHolder()
    val performanceSettings: PerformanceSettings = koinInject()
    // the getter builds a new flow on every call: remember it, or the collection restarts on each recomposition
    val reduceFlow = remember(performanceSettings) { performanceSettings.reduceAnimations }
    val reduceAnimations by reduceFlow.collectAsState(false)

    val musicNow by musicVm.nowPlaying.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val artTint by rememberArtworkTint(musicNow?.artUri?.toString(), scheme.primary, reduceAnimations)
    val accentTarget = when (current) {
        MediaSpace.Music -> artTint
        MediaSpace.Radio -> scheme.tertiary
        MediaSpace.Tv -> scheme.secondary
        else -> scheme.primary
    }
    val accent by animateColorAsState(
        accentTarget,
        animationSpec = if (reduceAnimations) snap() else tween(500),
        label = "mediaHubAccent",
    )
    val uiSettings: UiSettings = koinInject()
    val blurRadius by uiSettings.drawerBackgroundBlur.collectAsState(32)
    val t = MaterialTheme.transparency
    val hazeState = de.mm20.launcher2.ui.component.rememberVirtualAppBlur()
    var userShowBar by rememberSaveable { mutableStateOf(true) }

    if (needsUnlock) {
        androidx.compose.runtime.key(lockedApps, lockedTabs, selectedSpace.id) {
            de.mm20.launcher2.ui.component.AuthGate(
                enabled = true,
                title = stringResource(selectedSpace.label),
                unlocked = false,
                onUnlocked = { unlocks = unlocks.authorize(selectedSpace.id) },
                onCancelled = {
                    if (("media" in lockedApps && !unlocks.app) || !tabHistory.back()) {
                        backStack.removeLastOrNull()
                    }
                },
            ) {}
        }
    } else Surface(
        color = Color.Transparent,
        contentColor = scheme.onSurface,
        modifier = Modifier.fillMaxSize(),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale
        val wide = useMediaRail(maxWidth.value, maxHeight.value, scale)
        Row(Modifier.fillMaxSize()) {
        if (wide && current != null) HubNavigationRail(current, railSpaces) { dest ->
            tabHistory.select(dest.id)
        }
        Column(
            Modifier
                .weight(1f).fillMaxHeight()
                .then(if (wide) Modifier.navigationBarsPadding() else Modifier)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = 0.10f * t.surface),
                            Color.Transparent,
                        )
                    )
                )
                .statusBarsPadding()
        ) {
            Box(Modifier.weight(1f).fillMaxWidth().pointerInput(wide) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var moved = false
                    var multiplePointers = false
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        multiplePointers = multiplePointers || event.changes.any { it.id != down.id && it.pressed }
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        pressed = change.pressed
                        if (!wide && !moved && !multiplePointers && !pressed &&
                            change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                        ) userShowBar = false
                    }
                }
            }) {
                AnimatedContent(
                    targetState = current,
                    transitionSpec = {
                        val t = if (reduceAnimations) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val dir = if ((targetState?.ordinal ?: 0) >= (initialState?.ordinal ?: 0)) 1 else -1
                            (fadeIn(tween(220)) + slideInHorizontally(spring(0.8f, 400f)) { dir * it / 12 }) togetherWith
                                (fadeOut(tween(120)) + slideOutHorizontally(spring(0.8f, 400f)) { -dir * it / 12 })
                        }
                        t.using(SizeTransform(clip = false))
                    },
                    label = "mediaHubSpace",
                    modifier = Modifier.fillMaxSize(),
                ) { target ->
                    if (target != null) {
                        stateHolder.SaveableStateProvider(target.id) {
                            CompositionLocalProvider(
                                LocalInMediaHub provides true,
                                de.mm20.launcher2.ui.media.LocalMediaHubToolbar provides { actions ->
                                    HubToolbar(
                                        current = target,
                                        available = available,
                                        onSelect = { tabHistory.select(it.id) },
                                        onBack = { if (tabDispatcher?.back(backStack.lastOrNull()) != true) backStack.removeLastOrNull() },
                                        actions = actions,
                                        haze = hazeState,
                                        blurRadius = blurRadius,
                                    )
                                },
                            ) {
                                when (target) {
                                    MediaSpace.Music -> TelosMediaErrorBoundary("Music") {
                                        MusicScreen(
                                            openNowPlaying = openMusicPlayer,
                                            onOpenNowPlayingConsumed = { openMusicPlayer = false },
                                            onNowPlayingOpenChange = { musicNowPlayingOpen = it },
                                        )
                                    }
                                    MediaSpace.Radio -> TelosMediaErrorBoundary("Radio") { RadioDashboardScreen() }
                                    MediaSpace.Tv -> TelosMediaErrorBoundary("TV") { TvScreen() }
                                    MediaSpace.Video -> TelosMediaErrorBoundary("Video") { VideoScreen() }
                                    MediaSpace.YouTube -> TelosMediaErrorBoundary("YouTube") { de.mm20.launcher2.ui.media.youtube.YouTubeScreen(false, youtubeVm, initialLink.takeIf { initialSpace == "youtube" }, linkRequestId) }
                                    MediaSpace.YouTubeMusic -> TelosMediaErrorBoundary("YouTube Music") { de.mm20.launcher2.ui.media.youtube.YouTubeScreen(true, youtubeVm, initialLink.takeIf { initialSpace == "youtube_music" }, linkRequestId) }
                                    MediaSpace.Stremio -> TelosMediaErrorBoundary("Stremio") {
                                        de.mm20.launcher2.ui.media.stremio.StremioScreen(
                                            initialAddon = initialLink.takeIf { initialSpace == "stremio" },
                                            addonRequestId = linkRequestId,
                                            initialDetailType = stremioDetailType.takeIf { initialSpace == "stremio" },
                                            initialDetailId = stremioDetailId.takeIf { initialSpace == "stremio" },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (current == MediaSpace.YouTube || current == MediaSpace.YouTubeMusic) de.mm20.launcher2.ui.media.youtube.YouTubeMiniPlayer(youtubeVm, current == MediaSpace.YouTubeMusic) { music ->
                tabHistory.select(if (music) MediaSpace.YouTubeMusic.id else MediaSpace.YouTube.id)
            }
            if (current != null && !(current == MediaSpace.Music && musicNowPlayingOpen)) {
                HubMiniPlayer(
                    space = current,
                    musicVm = musicVm,
                    radioVm = radioVm,
                    tvVm = tvVm,
                    reduceAnimations = reduceAnimations,
                    haze = hazeState,
                    blurRadius = blurRadius,
                    onOpen = { target ->
                        if (target == MediaSpace.Music) openMusicPlayer = true
                        if (target == MediaSpace.Tv) tvVm.openPlayer()
                        tabHistory.select(target.id)
                    },
                )
                if (!wide) {
                    val isImeVisible = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
                    val barVisible = userShowBar && !isImeVisible
                    val showBarLabel = stringResource(I18nR.string.media_show_navigation)

                    Column(
                        modifier = Modifier.zIndex(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .pointerInput(Unit) {
                                    var distance = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = { distance = 0f },
                                        onVerticalDrag = { change, amount ->
                                            distance += amount
                                            if (distance < -viewConfiguration.touchSlop) { userShowBar = true; change.consume() }
                                        },
                                    )
                                }
                                .semantics { contentDescription = showBarLabel }
                                .clickable { userShowBar = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(TelosCyber.NeonCyan.copy(alpha = 0.7f))
                            )
                        }
                        AnimatedVisibility(visible = barVisible) {
                            HubBottomBar(
                                current = current,
                                groupSpaces = groupSpaces,
                                haze = hazeState,
                                blurRadius = blurRadius,
                                onSelect = { dest -> tabHistory.select(dest.id) },
                            )
                        }
                    }
                }
            }
        }
    }
        }
        }
}

/** Back, compact destination title, source chips, then the open screen's actions. */
@Composable
private fun HubToolbar(
    current: MediaSpace,
    available: List<MediaSpace>,
    onSelect: (MediaSpace) -> Unit,
    onBack: () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
    haze: de.mm20.launcher2.ui.component.VirtualAppBlur,
    blurRadius: Int,
) {
    var menu by remember { mutableStateOf(false) }
    var headsetSettings by rememberSaveable { mutableStateOf(false) }
    if (headsetSettings) HeadsetSettingsDialog { headsetSettings = false }
    val t = MaterialTheme.transparency
    val glass = MaterialTheme.colorScheme.surface.copy(alpha = t.elevatedSurface)
    Column(Modifier.fillMaxWidth().hubGlass(haze, blurRadius, glass)) {
        MediaToolbarHeader(
            title = stringResource(current.label),
            status = stringResource(current.groupLabel),
            onBack = onBack,
            onOpenSources = { menu = true },
            actions = actions,
            sourceMenu = {
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.telos_headset_playback_title)) },
                        onClick = { menu = false; headsetSettings = true },
                    )
                    available.forEach { source ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(source.label)) },
                            leadingIcon = { Icon(painterResource(source.icon), null) },
                            onClick = { onSelect(source); menu = false }
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun HubNavigationRail(current: MediaSpace, spaces: List<MediaSpace>, onSelect: (MediaSpace) -> Unit) {
    androidx.compose.material3.NavigationRail(
        modifier = Modifier.statusBarsPadding().navigationBarsPadding().width(100.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            spaces.forEach { source ->
                val isSelected = current == source
                androidx.compose.material3.NavigationRailItem(
                    selected = isSelected,
                    onClick = { onSelect(source) },
                    icon = {
                        de.mm20.launcher2.ui.component.TelosCyberIcon(
                            painter = painterResource(source.icon),
                            contentDescription = stringResource(source.label),
                            isSelected = isSelected,
                            accentColor = source.accentColor,
                            iconSize = 24.dp,
                            showIndicator = false,
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(source.label),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                        selectedIconColor = source.accentColor,
                        selectedTextColor = source.accentColor,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    )
                )
            }
        }
    }
}

@Composable
private fun HubBottomBar(
    current: MediaSpace,
    groupSpaces: List<MediaSpace>,
    haze: de.mm20.launcher2.ui.component.VirtualAppBlur,
    blurRadius: Int,
    onSelect: (MediaSpace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAudioMode = current.group == "listen"
    val t = MaterialTheme.transparency
    val glass = MaterialTheme.colorScheme.surface.copy(alpha = t.elevatedSurface)
    val haptic = LocalHapticFeedback.current

    AdaptiveNavigationBar(
        modifier = modifier.hubGlass(haze, blurRadius, glass),
        containerColor = Color.Transparent,
    ) {
        if (isAudioMode) {
            AdaptiveNavigationItem(
                selected = current == MediaSpace.Music,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Music)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.headphones_24px),
                        contentDescription = null,
                        isSelected = current == MediaSpace.Music,
                        accentColor = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan,
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text(stringResource(I18nR.string.au9_mediahub_space_music))
                },
            )
            AdaptiveNavigationItem(
                selected = current == MediaSpace.Radio,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Radio)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.ic_glyph_radio),
                        contentDescription = null,
                        isSelected = current == MediaSpace.Radio,
                        accentColor = de.mm20.launcher2.ui.component.TelosCyber.NeonGreen,
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text(stringResource(I18nR.string.au9_mediahub_space_radio))
                },
            )
            AdaptiveNavigationItem(
                selected = current == MediaSpace.YouTubeMusic,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.YouTubeMusic)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.ic_glyph_youtube_music),
                        contentDescription = null,
                        isSelected = current == MediaSpace.YouTubeMusic,
                        accentColor = Color(0xFFFF1744),
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text("YT Music")
                },
            )
            AdaptiveNavigationItem(
                selected = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Video)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.video_library_24px),
                        contentDescription = null,
                        isSelected = false,
                        accentColor = de.mm20.launcher2.ui.component.TelosCyber.NeonMagenta,
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text(stringResource(I18nR.string.telos_media_watch))
                },
            )
        } else {
            AdaptiveNavigationItem(
                selected = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Music)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.headphones_24px),
                        contentDescription = null,
                        isSelected = false,
                        accentColor = de.mm20.launcher2.ui.component.TelosCyber.NeonCyan,
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text(stringResource(I18nR.string.telos_media_listen))
                },
            )
            AdaptiveNavigationItem(
                selected = current == MediaSpace.Video,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Video)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.video_library_24px),
                        contentDescription = null,
                        isSelected = current == MediaSpace.Video,
                        accentColor = de.mm20.launcher2.ui.component.TelosCyber.NeonMagenta,
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text(stringResource(I18nR.string.au9_mediahub_space_video))
                },
            )
            AdaptiveNavigationItem(
                selected = current == MediaSpace.YouTube,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.YouTube)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.ic_glyph_youtube),
                        contentDescription = null,
                        isSelected = current == MediaSpace.YouTube,
                        accentColor = Color(0xFFFF1744),
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text("YouTube")
                },
            )
            AdaptiveNavigationItem(
                selected = current == MediaSpace.Tv,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Tv)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.tv_24px),
                        contentDescription = null,
                        isSelected = current == MediaSpace.Tv,
                        accentColor = de.mm20.launcher2.ui.component.TelosCyber.NeonOrange,
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text(stringResource(I18nR.string.au12_tvui_space_tv))
                },
            )
            AdaptiveNavigationItem(
                selected = current == MediaSpace.Stremio,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(MediaSpace.Stremio)
                },
                icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(BaseR.drawable.theaters_24px),
                        contentDescription = null,
                        isSelected = current == MediaSpace.Stremio,
                        accentColor = Color(0xFFD500F9),
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                },
                label = {
                    Text("Stremio")
                },
            )
        }
    }
}

/**
 * Mini player for music and radio (they are separate players with separate sessions). Shows the
 * player of the open space, or else the one that plays. Hidden on the video space.
 */
@Composable
private fun HubMiniPlayer(
    space: MediaSpace,
    musicVm: MusicViewModel,
    radioVm: RadioViewModel,
    tvVm: TvViewModel,
    reduceAnimations: Boolean,
    haze: de.mm20.launcher2.ui.component.VirtualAppBlur,
    blurRadius: Int,
    onOpen: (MediaSpace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionMs by musicVm.positionMs.collectAsStateWithLifecycle()
    val musicNow by musicVm.nowPlaying.collectAsStateWithLifecycle()
    val musicPlaying by musicVm.isPlaying.collectAsStateWithLifecycle()
    val radioVisible by radioVm.isVisible.collectAsStateWithLifecycle()
    val radioPlaying by radioVm.isPlaying.collectAsStateWithLifecycle()
    val stationName by radioVm.stationName.collectAsStateWithLifecycle()
    val radioMeta by radioVm.nowPlayingMetadata.collectAsStateWithLifecycle()
    val radioError by radioVm.error.collectAsStateWithLifecycle()
    val recordingState by radioVm.recordingState.collectAsStateWithLifecycle()
    val isRecording = recordingState is de.mm20.launcher2.comms.radio.RadioRecorder.State.Recording
    val context = LocalContext.current

    val tvChannel by tvVm.controller.currentChannel.collectAsStateWithLifecycle()
    val tvPlaying by tvVm.controller.isPlaying.collectAsStateWithLifecycle()
    val tvPlayerOpen by tvVm.playerOpen.collectAsStateWithLifecycle()

    val hasMusic = musicNow != null
    val hasTv = tvChannel != null
    val shown: MediaSpace? = when {
        space == MediaSpace.Music && hasMusic -> MediaSpace.Music
        // RadioDashboard owns its station bar (including scrollable controls).
        space == MediaSpace.Radio -> null
        space == MediaSpace.Tv && hasTv && !tvPlayerOpen -> MediaSpace.Tv
        else -> null
    }

    // keeps the last content while the bar slides out
    var last by remember { mutableStateOf(MediaSpace.Music) }
    LaunchedEffect(shown) { if (shown != null) last = shown }
    val display = shown ?: last

    AnimatedVisibility(
        visible = shown != null,
        enter = if (reduceAnimations) EnterTransition.None else slideInVertically(spring(0.8f, 400f)) { it } + fadeIn(),
        exit = if (reduceAnimations) ExitTransition.None else slideOutVertically(spring(0.8f, 400f)) { it } + fadeOut(),
        modifier = modifier,
    ) {
        val isMusic = display == MediaSpace.Music
        val isTv = display == MediaSpace.Tv
        val playing = if (isMusic) musicPlaying else if (isTv) tvPlaying else radioPlaying
        val unknownStation = stringResource(I18nR.string.au_radio_unknown_station)
        val unknownTitle = stringResource(I18nR.string.au9_mediahub_unknown_title)
        val tvSubtitle = stringResource(I18nR.string.au12_tvui_mini_subtitle)
        // the last TV channel stays while the bar slides out
        var lastTv by remember { mutableStateOf<de.mm20.launcher2.comms.tv.TvChannel?>(null) }
        if (tvChannel != null) lastTv = tvChannel
        val title = if (isMusic) musicNow?.title?.ifBlank { unknownTitle } ?: unknownTitle
        else if (isTv) lastTv?.name.orEmpty()
        else stationName.ifEmpty { unknownStation }
        val subtitle = if (isMusic) musicNow?.artist.orEmpty()
        else if (isTv) tvSubtitle
        else radioError?.let { stringResource(it) } ?: radioMeta

        val scheme = MaterialTheme.colorScheme
        val artUrl = if (isMusic) musicNow?.artUri?.toString() else null
        val cardShape = RoundedCornerShape(8.dp)
        val haptic = LocalHapticFeedback.current
        val duration = musicNow?.durationMs ?: 0L
        val miniAccent = when {
            isMusic -> TelosCyber.NeonCyan
            isTv -> TelosCyber.NeonMagenta
            else -> TelosCyber.NeonGreen
        }
        val miniShape = RoundedCornerShape(24.dp)

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = miniShape,
            color = Color.Transparent,
            contentColor = scheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .telosTechSurface(borderColor = miniAccent, shape = miniShape),
        ) {
            Box {
            Row(
                Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = stringResource(I18nR.string.au9_mediahub_open_player)) { onOpen(display) }
                        .padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isTv && lastTv != null) {
                        de.mm20.launcher2.ui.media.tv.TvLogo(
                            lastTv!!,
                            modifier = Modifier.size(48.dp),
                            corner = 8.dp,
                            plate = false,
                        )
                    } else {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(if (isMusic) BaseR.drawable.music_note_24px else BaseR.drawable.ic_glyph_radio),
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                        )
                        val art = artUrl
                        if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotEmpty()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!isMusic && !isTv && radioError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        when {
                            isMusic -> musicVm.togglePlayPause()
                            isTv -> if (tvPlaying) tvVm.controller.pause() else tvVm.controller.resume()
                            else -> radioVm.togglePlayPause()
                        }
                    }
                ) {
                    Icon(
                        painterResource(if (playing) BaseR.drawable.pause_24px else BaseR.drawable.play_arrow_24px),
                        contentDescription = stringResource(if (playing) I18nR.string.au_music_pause else I18nR.string.hc_play),
                    )
                }
                if (isMusic) {
                    IconButton(onClick = { musicVm.next() }) {
                        Icon(painterResource(BaseR.drawable.skip_next_24px), contentDescription = stringResource(I18nR.string.hc_next))
                    }
                } else {
                    if (!isTv) {
                        IconButton(onClick = {
                            radioVm.toggleRecording(context)?.let { android.widget.Toast.makeText(context, context.getString(it), android.widget.Toast.LENGTH_SHORT).show() }
                        }) {
                            Icon(
                                painterResource(if (isRecording) BaseR.drawable.radio_button_checked_24px else BaseR.drawable.radio_button_unchecked_24px),
                                contentDescription = stringResource(if (isRecording) I18nR.string.au2_radio2_stop_recording else I18nR.string.au2_radio2_record),
                                tint = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    // a radio or TV stream has no next track: stop ends it and removes the bar
                    IconButton(onClick = { if (isTv) tvVm.stop() else radioVm.stop() }) {
                        Icon(painterResource(BaseR.drawable.close_24px), contentDescription = stringResource(I18nR.string.hc_stop))
                    }
                }
            }
            if (isMusic && duration > 0L) {
                val frac = (positionMs.toFloat() / duration).coerceIn(0f, 1f)
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(scheme.onSurface.copy(alpha = 0.08f))) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(scheme.primary))
                }
            }
            }
        }
        }
    }
}

@Suppress("UNUSED_PARAMETER")
private fun Modifier.hubGlass(haze: de.mm20.launcher2.ui.component.VirtualAppBlur, blur: Int, color: Color): Modifier =
    this.frostedGlass(color)

@Composable
private fun HeadsetSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf<HeadsetPlayback.Options?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        options = withContext(Dispatchers.IO) { HeadsetPlayback.load(context) }
    }
    val current = options ?: return
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.telos_headset_playback_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(I18nR.string.telos_headset_playback_summary))
                HeadsetOption(
                    stringResource(I18nR.string.telos_headset_playback_enable),
                    current.enabled,
                    !saving,
                ) { options = current.copy(enabled = it) }
                HeadsetPlayback.Source.entries.forEach { source ->
                    HeadsetOption(
                        stringResource(MediaSpace.valueOf(source.name).label),
                        source in current.sources,
                        current.enabled && !saving,
                    ) { checked ->
                        options = current.copy(
                            sources = if (checked) current.sources + source else current.sources - source,
                        )
                    }
                }
                if (failed) Text(stringResource(I18nR.string.telos_headset_playback_save_failed))
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                saving = true
                failed = false
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { HeadsetPlayback.save(context, current) }
                        onDismiss()
                    } catch (_: java.io.IOException) {
                        failed = true
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun HeadsetOption(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun TelosMediaErrorBoundary(spaceName: String, content: @Composable () -> Unit) {
    var hasError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    if (hasError) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⚠️ $spaceName encountered a temporary issue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (errorMessage.isNotBlank()) Text(errorMessage, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { hasError = false }) { Text(stringResource(I18nR.string.hc_retry)) }
            }
        }
    } else {
        content()
    }
}
