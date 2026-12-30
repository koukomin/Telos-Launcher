package de.mm20.launcher2.ui.media.photos

import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.utils.formatRecordingDuration
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.ui.res.stringResource
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechCard
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.viewinterop.AndroidView
import de.mm20.launcher2.ui.component.rememberVirtualAppBlur
import de.mm20.launcher2.ui.theme.transparency.transparency
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.layout.onSizeChanged
import de.mm20.launcher2.ui.media.validViewerGesture
import de.mm20.launcher2.ui.media.viewerPanLimit
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideCompositionLocals
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.theme.LauncherTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Full screen photo viewer with pinch zoom, EXIF editor and metadata-free sharing. */
class PhotoViewerActivity : BaseActivity() {

    private var gallery: PhotoViewerSession.Selection? = null

    override fun onRetainCustomNonConfigurationInstance(): Any? = gallery

    override fun onStart() {
        super.onStart()
        de.mm20.launcher2.base.VirtualAppGuard.enter(this, "telos_photos_app://photos")
    }

    override fun onStop() {
        de.mm20.launcher2.base.VirtualAppGuard.leave(this, "telos_photos_app://photos")
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val retained = lastCustomNonConfigurationInstance as? PhotoViewerSession.Selection
        lifecycleScope.launch {
            gallery = retained ?: withContext(Dispatchers.IO) {
                PhotoViewerSession.load(applicationContext, intent.getStringExtra(PhotoViewerSession.EXTRA))
            }
            val selection = gallery
            @Suppress("DEPRECATION")
            val uris = selection?.items?.map { it.uri } ?: intent.getStringArrayListExtra(EXTRA_URIS)?.map { Uri.parse(it) }
                ?: intent.data?.let { listOf(it) }
                ?: intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { listOf(it) }
            if (uris.isNullOrEmpty()) { finish(); return@launch }
            val start = (selection?.start ?: intent.getIntExtra(EXTRA_INDEX, 0)).coerceIn(0, uris.size - 1)
            setContent {
                ProvideCompositionLocals {
                    LauncherTheme { PhotoViewer(uris, start, selection?.items, onClose = { finish() }) }
                }
            }
        }
    }

    companion object {
        const val EXTRA_URIS = "de.mm20.launcher2.photos.URIS"
        const val EXTRA_INDEX = "de.mm20.launcher2.photos.INDEX"
    }
}

@Composable
private fun ZoomableImage(
    uri: Uri,
    onTap: () -> Unit,
    onScale: (Float) -> Unit = {},
    swipeDownEnabled: Boolean = true,
    onSwipeDown: () -> Unit = {},
) {
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var dismissY by remember(uri) { mutableFloatStateOf(0f) }
    var viewport by remember(uri) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var aspect by remember(uri) { mutableFloatStateOf(0f) }
    LaunchedEffect(viewport, aspect) {
        val limit = viewerPanLimit(androidx.compose.ui.geometry.Size(viewport.width.toFloat(), viewport.height.toFloat()), aspect, scale)
        offset = androidx.compose.ui.geometry.Offset(offset.x.coerceIn(-limit.x, limit.x), offset.y.coerceIn(-limit.y, limit.y))
        dismissY = 0f
    }
    AsyncImage(
        onSuccess = { loaded ->
            val image = loaded.result.drawable
            if (image.intrinsicHeight > 0) aspect = image.intrinsicWidth.toFloat() / image.intrinsicHeight
        },
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it }
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1f) { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero } else {
                            // zoom in around the tapped point
                            val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                            val limit = viewerPanLimit(androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()), aspect, 2.5f)
                            val raw = (tap - c) * (1f - 2.5f)
                            scale = 2.5f
                            offset = androidx.compose.ui.geometry.Offset(raw.x.coerceIn(-limit.x, limit.x), raw.y.coerceIn(-limit.y, limit.y))
                        }
                    },
                )
            }
            .pointerInput(uri) {
                // Only a pinch, or a drag while zoomed in, is taken here. A single finger on a photo
                // that is not zoomed is left to the pager, so that swiping to the next photo works.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (!validViewerGesture(centroid, zoom) || !validViewerGesture(pan, 1f)) {
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }
                            val newScale = (scale * zoom).coerceIn(1f, 8f)
                            val f = newScale / scale
                            // the layer scales around its centre: keep the point between the fingers where it is
                            val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                            scale = newScale
                            offset = if (scale > 1f) {
                                // the photo cannot be dragged out of the screen
                                val limit = viewerPanLimit(androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()), aspect, scale)
                                val raw = (centroid - c) * (1f - f) + offset * f + pan
                                androidx.compose.ui.geometry.Offset(raw.x.coerceIn(-limit.x, limit.x), raw.y.coerceIn(-limit.y, limit.y))
                            } else androidx.compose.ui.geometry.Offset.Zero
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(scale, swipeDownEnabled) {
                if (!swipeDownEnabled || scale > 1.02f) { dismissY = 0f; return@pointerInput }
                detectDragGestures(
                    onDragEnd = {
                        if (dismissY > size.height * 0.18f) onSwipeDown()
                        dismissY = 0f
                    },
                    onDragCancel = { dismissY = 0f },
                    onDrag = { change, drag ->
                        if (drag.y > 0 && kotlin.math.abs(drag.y) > kotlin.math.abs(drag.x)) {
                            dismissY += drag.y
                            change.consume()
                        }
                    },
                )
            }
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y + dismissY,
                alpha = (1f - dismissY / 1200f).coerceIn(0.4f, 1f),
            ),
    )
    LaunchedEffect(scale) { onScale(scale) }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PagerVideo(uri: Uri, onTap: () -> Unit) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }
    DisposableEffect(uri) {
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.play()
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    LaunchedEffect(player) {
        while (true) {
            isPlaying = player.isPlaying
            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(200)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    setOnClickListener { onTap() }
                }
            },
            modifier = Modifier.fillMaxSize().clickable { onTap() },
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .telosTechCard(borderColor = TelosCyber.NeonCyan, shape = RoundedCornerShape(18.dp), backgroundColor = Color(0xFF0D0E15))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = {
                        if (player.isPlaying) player.pause() else player.play()
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, TelosCyber.NeonCyan, CircleShape)
                ) {
                    Icon(
                        painter = painterResource(if (isPlaying) BaseR.drawable.pause_24px else BaseR.drawable.play_arrow_24px),
                        contentDescription = null,
                        tint = TelosCyber.NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Text(
                    text = formatRecordingDuration(currentPositionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )

                Slider(
                    value = currentPositionMs.toFloat(),
                    onValueChange = { seekVal ->
                        player.seekTo(seekVal.toLong())
                        currentPositionMs = seekVal.toLong()
                    },
                    valueRange = 0f..kotlin.math.max(1f, durationMs.toFloat()),
                    colors = SliderDefaults.colors(
                        thumbColor = TelosCyber.NeonCyan,
                        activeTrackColor = TelosCyber.NeonCyan,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = formatRecordingDuration(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }
    }
}

private val staticPhotoWallpaperTargets = listOf(
    I18nR.string.preference_wallpaper_set_home to de.mm20.launcher2.wallpapers.StaticWallpaperTarget.Home,
    I18nR.string.preference_wallpaper_set_lock to de.mm20.launcher2.wallpapers.StaticWallpaperTarget.Lock,
    I18nR.string.preference_wallpaper_set_both to de.mm20.launcher2.wallpapers.StaticWallpaperTarget.Both)

@Composable
private fun PhotoViewer(uris: List<Uri>, start: Int, items: List<PhotoItem>?, onClose: () -> Unit) {
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = start) { uris.size }
    var chrome by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showOcr by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var slideshowSettings by remember { mutableStateOf(false) }
    var slideshowRequested by remember { mutableStateOf(false) }
    var slideshow by remember { mutableStateOf(false) }
    var slideSeconds by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(5) }
    var slideShuffle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val shuffled = remember(uris) { SlideshowOrder() }
    val photoPages by produceState<List<Int>>(emptyList(), uris, slideshowRequested) {
        value = if (!slideshowRequested) emptyList()
        else if (items != null) items.indices.filter { !items[it].isVideo }
        else withContext(Dispatchers.IO) {
            uris.indices.filter { index ->
                runCatching { !context.contentResolver.getType(uris[index]).orEmpty().startsWith("video/") }.getOrDefault(false)
            }
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) slideshow = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(slideshow, slideSeconds, slideShuffle, photoPages, pager.settledPage, chrome, slideshowSettings) {
        if (slideshow && !chrome && !slideshowSettings && photoPages.size > 1) {
            delay(slideSeconds * 1000L)
            val next = if (slideShuffle) shuffled.next(photoPages, pager.settledPage)
            else photoPages.firstOrNull { it > pager.currentPage } ?: photoPages.first()
            pager.animateScrollToPage(next)
        }
    }
    if (slideshowSettings) AlertDialog(
        onDismissRequest = { slideshowSettings = false },
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.viewer_slideshow)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(I18nR.string.hc_delay_seconds))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 5, 10).forEach { seconds ->
                        FilterChip(selected = slideSeconds == seconds, onClick = { slideSeconds = seconds }, label = { Text(stringResource(I18nR.string.au_capture_seconds, seconds)) })
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { slideShuffle = !slideShuffle }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = slideShuffle, onCheckedChange = { slideShuffle = it })
                    Text(stringResource(I18nR.string.hc_shuffle))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = photoPages.size > 1 || slideshow, onClick = { slideshow = !slideshow; slideshowSettings = false; if (slideshow) chrome = false }) {
                Text(stringResource(if (slideshow) I18nR.string.music_widget_pause else I18nR.string.music_widget_play))
            }
        },
        dismissButton = { TextButton(onClick = { slideshowSettings = false }) { Text(stringResource(I18nR.string.hc_close)) } },
    )
    var starred by remember { mutableStateOf(false) }
    var wallpaperTagged by remember { mutableStateOf(false) }
    var wallpaperUri by remember { mutableStateOf<Uri?>(null) }
    var settingWallpaper by remember { mutableStateOf(false) }
    val wallpaperScope = rememberCoroutineScope()
    val wallpapers = org.koin.compose.koinInject<de.mm20.launcher2.wallpapers.WallpapersService>()
    wallpaperUri?.let { selectedUri ->
        AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { if (!settingWallpaper) wallpaperUri = null },
            title = { TelosCyberHeading {  Text(stringResource(I18nR.string.wallpaper_target_dialog_title))  } },
            text = { Column {
                staticPhotoWallpaperTargets.forEach { (label, target) ->
                    TextButton(enabled = !settingWallpaper, onClick = {
                        settingWallpaper = true
                        wallpaperScope.launch {
                            try {
                                val ok = wallpapers.setStaticWallpaper(selectedUri, target)
                                Toast.makeText(context, context.getString(if (ok) I18nR.string.wallpaper_set_success else I18nR.string.wallpaper_set_failure), Toast.LENGTH_SHORT).show()
                                wallpaperUri = null
                            } finally { settingWallpaper = false }
                        }
                    }) { Text(stringResource(label)) }
                }
                if (settingWallpaper) LinearProgressIndicator(Modifier.fillMaxWidth())
            } },
            confirmButton = { TextButton(enabled = !settingWallpaper, onClick = { wallpaperUri = null }) { Text(stringResource(I18nR.string.hc_cancel)) } })
    }
    val current = uris[pager.currentPage]
    val mime = remember(current) { items?.get(pager.currentPage)?.mime ?: runCatching { context.contentResolver.getType(current) }.getOrNull().orEmpty() }
    val isVideo = mime.startsWith("video/")
    val blur = rememberVirtualAppBlur()
    val onWhite = Color.White

    LaunchedEffect(current) {
        starred = ViewerLibrary.isFavorite(context, current)
        wallpaperTagged = ViewerLibrary.isWallpaper(context, current)
    }

    if (confirmDelete) de.mm20.launcher2.ui.trash.UriDeleteDialog(current, onClose, { confirmDelete = false })

    var pendingWrite by remember { mutableStateOf<(() -> Unit)?>(null) }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) pendingWrite?.invoke()
        pendingWrite = null
    }
    fun withWriteAccess(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 30 && current.authority == MediaStore.AUTHORITY) {
            pendingWrite = action
            val sender = MediaStore.createWriteRequest(context.contentResolver, listOf(current)).intentSender
            writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } else action()
    }

    fun share(uri: Uri) {
        wallpaperScope.launch {
            val ok = withContext(Dispatchers.IO) { ShareActions.shareUris(context, listOf(uri)) }
            if (!ok) Toast.makeText(context, I18nR.string.au20_viewer_share_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 1f - MaterialTheme.transparency.background * 0.15f))
            ,
    ) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val uri = uris[page]
            val pageMime = remember(uri) { items?.get(page)?.mime ?: runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty() }
            if (pageMime.startsWith("video/")) {
                PagerVideo(uri) { chrome = !chrome }
            } else {
                ZoomableImage(
                    uri = uri,
                    onTap = { chrome = !chrome },
                    onSwipeDown = onClose,
                )
            }
        }
        if (chrome) {
            ViewerTopChrome(blur) {
                IconButton(onClick = onClose) {
                    Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back), tint = onWhite)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${pager.currentPage + 1} / ${uris.size}",
                    color = onWhite,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Box {
                    IconButton(onClick = { more = true }) {
                        Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.hc_more), tint = onWhite)
                    }
                    TelosDropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        if (!isVideo) DropdownMenuItem(
                            text = { Text("OCR") },
                            onClick = { more = false; showOcr = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.viewer_slideshow)) },
                            onClick = { more = false; slideshowRequested = true; slideshowSettings = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.viewer_set_wallpaper)) },
                            onClick = {
                                more = false
                                if (isVideo || mime == "image/gif") {
                                    wallpaperScope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            wallpapers.setVideoWallpaper(current, false)
                                        }
                                        Toast.makeText(
                                            context,
                                            context.getString(if (ok) I18nR.string.wallpaper_set_success else I18nR.string.wallpaper_set_failure),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        if (ok) context.tryStartActivity(wallpapers.getActivationIntent())
                                    }
                                } else wallpaperUri = current
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (wallpaperTagged) I18nR.string.viewer_remove_from_wallpapers
                                        else I18nR.string.viewer_add_to_wallpapers,
                                    ),
                                )
                            },
                            onClick = {
                                more = false
                                wallpaperTagged = ViewerLibrary.toggleWallpaper(context, current)
                            },
                        )
                        if (Build.VERSION.SDK_INT >= 30 && current.authority == MediaStore.AUTHORITY) {
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.hc_delete)) },
                                onClick = { more = false; confirmDelete = true },
                            )
                        }
                    }
                }
            }
            ViewerPillBar(
                blur, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                photoBackdrop = current.takeIf { !isVideo && mime != "image/gif" },
            ) {
                ViewerAction(BaseR.drawable.share_24px, stringResource(I18nR.string.hc_share)) { share(current) }
                ViewerAction(BaseR.drawable.favorite_24px, stringResource(I18nR.string.viewer_favorite), selected = starred) {
                    starred = ViewerLibrary.toggleFavorite(context, current)
                }
                if (!isVideo) {
                    ViewerAction(BaseR.drawable.tune_24px, stringResource(I18nR.string.hc_edit)) {
                        context.startActivity(Intent(context, PhotoEditorActivity::class.java).setData(current))
                    }
                }
                if (Build.VERSION.SDK_INT >= 30 && current.authority == MediaStore.AUTHORITY) {
                    ViewerAction(BaseR.drawable.delete_24px, stringResource(I18nR.string.hc_delete)) { confirmDelete = true }
                }
                ViewerAction(BaseR.drawable.info_24px, stringResource(I18nR.string.hc_details)) { showInfo = true }
            }
        }
    }

    var sharingClean by remember { mutableStateOf(false) }
    if (showInfo) {
        ExifDialog(
            uri = current,
            onDismiss = { showInfo = false },
            withWriteAccess = ::withWriteAccess,
            sharingClean = sharingClean,
            canShareClean = !isVideo,
            onShareClean = { png ->
                val selectedUri = current
                sharingClean = true
                wallpaperScope.launch {
                    try {
                        val cleanUri = withContext(Dispatchers.IO) {
                            PhotoExif.cleanCopy(context, selectedUri, png)?.let { file ->
                                runCatching {
                                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                }.getOrElse { file.delete(); null }
                            }
                        }
                        if (cleanUri != null) share(cleanUri)
                        else Toast.makeText(context, I18nR.string.hc_could_not_create_a_copy, Toast.LENGTH_SHORT).show()
                    } finally {
                        sharingClean = false
                    }
                }
            },
        )
    }
    if (showOcr) {
        OcrSheet(current) { showOcr = false }
    }
}

@Composable
internal fun ViewerAction(icon: Int, label: String, selected: Boolean? = null, onClick: () -> Unit) {
    val action = if (selected == null) Modifier.clickable(onClick = onClick) else
        Modifier.toggleable(value = selected, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = { onClick() })
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = action.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null,
            modifier = if (selected == true) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp) else Modifier,
            tint = if (selected == true) MaterialTheme.colorScheme.onPrimary else androidx.compose.material3.LocalContentColor.current)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ExifDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    withWriteAccess: (() -> Unit) -> Unit,
    sharingClean: Boolean,
    canShareClean: Boolean,
    onShareClean: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val info = remember(uri, reload) { PhotoExif.read(context.contentResolver, uri) }
    val edits = remember(uri, reload) {
        mutableStateMapOf<String, String>().apply { info?.values?.let { putAll(it) } }
    }
    var editing by remember { mutableStateOf(false) }

    fun done(ok: Boolean) {
        Toast.makeText(context, context.getString(if (ok) I18nR.string.hc_done else I18nR.string.au_viewer_metadata_unsupported), Toast.LENGTH_SHORT).show()
        reload++
    }

    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_details))  } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (info == null) {
                    Text(stringResource(I18nR.string.hc_no_metadata_available))
                } else {
                    if (info.width > 0 && info.height > 0) Text("${info.width} × ${info.height}", style = MaterialTheme.typography.bodyMedium)
                    info.latLong?.let {
                        Text(
                            stringResource(I18nR.string.au_viewer_location, "%.5f, %.5f".format(it[0], it[1])),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    for ((labelRes, tag) in PhotoExif.tags) {
                        val label = stringResource(labelRes)
                        if (editing) {
                            OutlinedTextField(
                                value = edits[tag].orEmpty(),
                                onValueChange = { edits[tag] = it },
                                label = { Text(label) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            )
                        } else if (info.values[tag].orEmpty().isNotBlank()) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(info.values[tag].orEmpty(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
                        }
                    }
                    if (!editing) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            if (info.hasGps) {
                                AssistChip(onClick = {
                                    withWriteAccess { done(PhotoExif.strip(context.contentResolver, uri, gpsOnly = true)) }
                                }, label = { Text(stringResource(I18nR.string.hc_remove_location)) })
                            }
                            AssistChip(onClick = {
                                withWriteAccess { done(PhotoExif.strip(context.contentResolver, uri, gpsOnly = false)) }
                            }, label = { Text(stringResource(I18nR.string.hc_remove_all)) })
                        }
                    }
                }
                if (!editing && canShareClean) {
                    listOf(false, true).forEach { png ->
                        AssistChip(
                            onClick = { onShareClean(png) },
                            enabled = !sharingClean,
                            label = { Text(stringResource(I18nR.string.hc_share_without_metadata) + if (png) " · PNG" else " · JPEG") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (editing) {
                TextButton(onClick = {
                    withWriteAccess { done(PhotoExif.write(context.contentResolver, uri, edits.toMap())); editing = false }
                }) { Text(stringResource(I18nR.string.hc_save)) }
            } else if (info != null) {
                TextButton(onClick = { editing = true }) { Text(stringResource(I18nR.string.hc_edit)) }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (editing) editing = false else onDismiss() }) {
                Text(stringResource(if (editing) I18nR.string.hc_cancel else I18nR.string.hc_close))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OcrSheet(uri: Uri, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var extractedText by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    @Suppress("DEPRECATION")
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    LaunchedEffect(uri) {
        loading = true
        extractedText = de.mm20.launcher2.ui.camera.DocumentScanEngine.recognizeText(context, uri)
        loading = false
    }

    TelosBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(I18nR.string.ocr_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(I18nR.string.ocr_scanning), style = MaterialTheme.typography.bodyMedium)
            } else if (extractedText.isNullOrBlank()) {
                Text(stringResource(I18nR.string.ocr_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(extractedText!!, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()))
                }
                val copiedMessage = stringResource(I18nR.string.ocr_copied)
                Button(
                    onClick = {
                        @Suppress("DEPRECATION")
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(extractedText!!))
                        Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(painterResource(BaseR.drawable.content_copy_24px), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(I18nR.string.ocr_copy))
                }
            }
        }
    }
}
