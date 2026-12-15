package de.mm20.launcher2.ui.media.video
import de.mm20.launcher2.ui.utils.formatVideoDuration
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import coil.request.ImageRequest
import coil.request.SuccessResult
import de.mm20.launcher2.comms.media.video.ResumeStore
import de.mm20.launcher2.comms.media.video.VideoItem
import kotlin.collections.*
import de.mm20.launcher2.comms.media.video.VideoMeta
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import de.mm20.launcher2.ui.component.dragSelectList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** The dominant colour of a poster, used to tint the header of the detail page. Cached per poster address. */
internal object PosterTint {
    private const val NONE = 0
    private val cache = LruCache<String, Int>(200)

    /** Null when the poster cannot be loaded or has no usable colour */
    suspend fun of(context: Context, url: String): Color? {
        cache.get(url)?.let { return if (it == NONE) null else Color(it) }
        val color = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context).data(url).size(48, 72).allowHardware(false).build()
                val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                bitmap?.let { dominant(it) }
            }.getOrNull()
        }
        cache.put(url, color ?: NONE)
        return color?.let { Color(it) }
    }

    /** Average of the colourful, not too dark and not too bright pixels, weighted by saturation */
    private fun dominant(bitmap: android.graphics.Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var total = 0.0
        val hsv = FloatArray(3)
        for (p in pixels) {
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[2] < 0.15f || hsv[2] > 0.95f) continue
            val weight = (hsv[1] * hsv[1] + 0.02f).toDouble()
            r += android.graphics.Color.red(p) * weight
            g += android.graphics.Color.green(p) * weight
            b += android.graphics.Color.blue(p) * weight
            total += weight
        }
        if (total <= 0.0) return null
        return android.graphics.Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt())
    }
}

internal enum class HomeChip { Movies, Series, Other, Recent, Unwatched, Folders, Year, Rating, Duration }

/** A translucent gradient from [tint] at the top to nothing, behind a header. Animated unless animations are reduced. */
@Composable
internal fun TintedHeader(tint: Color?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduce by koinInject<PerformanceSettings>().reduceAnimations.collectAsState(false)
    val base = MaterialTheme.colorScheme.surface
    val target = (tint ?: MaterialTheme.colorScheme.primaryContainer).copy(alpha = if (tint != null) 0.55f else 0.25f)
    val color by animateColorAsState(target, if (reduce) snap() else tween(500), label = "videoTint")
    Box(modifier.background(Brush.verticalGradient(listOf(color, base.copy(alpha = 0f))))) { content() }
}

/** The home of Telos Video: category chips on top, shelves below (or the chosen category alone) */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoHome(
    all: List<VideoItem>,
    continueWatching: List<VideoItem>,
    movies: List<VideoGroup>,
    series: List<VideoGroup>,
    others: List<VideoItem>,
    folders: List<VideoGroup>,
    metas: Map<String, VideoMeta?>,
    showContinue: Boolean,
    stremioWatching: List<de.mm20.launcher2.comms.stremio.WatchProgress> = emptyList(),
    onContinueStremio: ((de.mm20.launcher2.comms.stremio.WatchProgress) -> Unit)? = null,
    onOpenGroup: (VideoGroup) -> Unit,
) {
    val context = LocalContext.current
    val recent = remember(all) { all.sortedByDescending { it.dateAddedSeconds }.take(60) }
    val sharedContinue = remember(continueWatching, stremioWatching, libraryVersion.intValue) {
        (continueWatching.map { ResumeStore.lastWatched(context, it.uri) to it } +
            stremioWatching.map { it.watchedAt to it }).sortedByDescending { it.first }
    }
    val unwatched = remember(all, libraryVersion.intValue) { all.filter { ResumeStore.progress(context, it.uri) < 0.02f } }
    val sortedByYear = remember(movies, metas) {
        movies.sortedBy { -(metas[metaKey(it)]?.year?.toIntOrNull() ?: it.year ?: 0) }
    }
    val sortedByRating = remember(movies, metas) {
        movies.sortedBy { -(metas[metaKey(it)]?.rating?.toInt() ?: 0) }
    }
    val sortedByDuration = remember(all) {
        all.sortedByDescending { it.durationMs }
    }
    val chips = remember(movies, series, others, recent, unwatched, folders) {
        buildList {
            if (movies.isNotEmpty()) add(HomeChip.Movies)
            if (series.isNotEmpty()) add(HomeChip.Series)
            if (others.isNotEmpty()) add(HomeChip.Other)
            if (recent.isNotEmpty()) add(HomeChip.Recent)
            if (unwatched.isNotEmpty()) add(HomeChip.Unwatched)
            if (folders.isNotEmpty()) add(HomeChip.Folders)
            if (movies.isNotEmpty()) add(HomeChip.Year)
            if (movies.isNotEmpty()) add(HomeChip.Rating)
            if (all.isNotEmpty()) add(HomeChip.Duration)
        }
    }
    var selected by rememberSaveable { mutableStateOf<HomeChip?>(null) }
    val chip = selected?.takeIf { it in chips }
    Column(Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(chips) { c ->
                FilterChip(
                    selected = chip == c,
                    onClick = { selected = if (chip == c) null else c },
                    shape = CircleShape,
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    label = {
                        Text(
                            when (c) {
                                HomeChip.Movies -> stringResource(I18nR.string.au_video_tab_movies)
                                HomeChip.Series -> stringResource(I18nR.string.au_video_tab_series)
                                HomeChip.Other -> stringResource(I18nR.string.au7_vidfolders_tab_other)
                                HomeChip.Recent -> stringResource(I18nR.string.au10_video_chip_recent)
                                HomeChip.Unwatched -> stringResource(I18nR.string.au10_video_chip_unwatched)
                                HomeChip.Folders -> stringResource(I18nR.string.au_video_tab_folders)
                                HomeChip.Year -> "Year"
                                HomeChip.Rating -> "Rating"
                                HomeChip.Duration -> "Duration"
                            }
                        )
                    },
                )
            }
        }
        val empty = stringResource(I18nR.string.au10_video_nothing_here)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (chip) {
                HomeChip.Movies -> PosterGrid(movies, metas, empty, onOpenGroup)
                HomeChip.Series -> PosterGrid(series, metas, empty, onOpenGroup)
                HomeChip.Other -> VideoList(others) { openPlayer(context, others, it) }
                HomeChip.Recent -> VideoList(recent) { openPlayer(context, recent, it) }
                HomeChip.Unwatched -> VideoList(unwatched) { openPlayer(context, unwatched, it) }
                HomeChip.Folders -> GroupList(folders, empty, onOpenGroup)
                HomeChip.Year -> PosterGrid(sortedByYear, metas, empty, onOpenGroup)
                HomeChip.Rating -> PosterGrid(sortedByRating, metas, empty, onOpenGroup)
                HomeChip.Duration -> VideoList(sortedByDuration) { openPlayer(context, sortedByDuration, it) }
                null -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (showContinue && stremioWatching.isNotEmpty() && onContinueStremio != null) {
                        item(key = "shared-continue") {
                            Column {
                                ShelfTitle(stringResource(I18nR.string.hc_continue_watching))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(sharedContinue, key = { (_, item) ->
                                        when (item) {
                                            is VideoItem -> "video:${item.uri}"
                                            is de.mm20.launcher2.comms.stremio.WatchProgress -> "stremio:${item.type}:${item.id}"
                                            else -> error("Unknown continue-watching item")
                                        }
                                    }) { (_, item) ->
                                        if (item is VideoItem) {
                                            WideCard(item) { openPlayer(context, continueWatching, continueWatching.indexOf(item)) }
                                        } else {
                                        val progress = item as de.mm20.launcher2.comms.stremio.WatchProgress
                                        Card(
                                            onClick = { onContinueStremio(progress) },
                                            modifier = Modifier.width(200.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                        ) {
                                            if (!progress.poster.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = progress.poster,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxWidth().height(112.dp),
                                                )
                                            }
                                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(stringResource(I18nR.string.au22_stremio_label), style = MaterialTheme.typography.labelMedium)
                                                Text(progress.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                if (progress.videoTitle.isNotBlank()) {
                                                    Text(progress.videoTitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                                de.mm20.launcher2.comms.stremio.StremioProgressState.resumeUi(
                                                    progress.positionMs, progress.durationMs, progress.resumePercent,
                                                )?.let { resume ->
                                                    val minutes = resume.remainingMs?.let { ((it + 59_999L) / 60_000L).toInt().coerceAtLeast(1) }
                                                    Text(
                                                        if (minutes != null) stringResource(I18nR.string.au22_stremio_remaining_min, minutes)
                                                        else stringResource(I18nR.string.au22_stremio_percent, resume.percent),
                                                        style = MaterialTheme.typography.bodySmall,
                                                    )
                                                    LinearProgressIndicator(progress = { resume.fraction }, modifier = Modifier.fillMaxWidth())
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (showContinue && continueWatching.isNotEmpty() &&
                        (stremioWatching.isEmpty() || onContinueStremio == null)) {
                        item(key = "hero") {
                            HeroCard(continueWatching.first()) { openPlayer(context, continueWatching, 0) }
                        }
                        if (continueWatching.size > 1) {
                            val rest = continueWatching.drop(1)
                            item(key = "s-continue") {
                                Column {
                                    ShelfTitle(stringResource(I18nR.string.hc_continue_watching))
                                    val state = rememberLazyListState()
                                    val selection = LocalVideoSelection.current
                                    LazyRow(state = state, modifier = Modifier.dragSelectList(state, rest.map { it.uri.toString() }) { keys -> selection?.let { it.keys = it.keys + keys } },
                                        contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(rest, key = { it.uri.toString() }) { v ->
                                            WideCard(v) { openPlayer(context, continueWatching, continueWatching.indexOf(v)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (recent.isNotEmpty()) {
                        val shelf = recent.take(20)
                        item(key = "s-recent") {
                            Column {
                                ShelfTitle(stringResource(I18nR.string.au10_video_recently_added), onMore = { selected = HomeChip.Recent })
                                val state = rememberLazyListState()
                                val selection = LocalVideoSelection.current
                                LazyRow(state = state, modifier = Modifier.dragSelectList(state, shelf.map { it.uri.toString() }) { keys -> selection?.let { it.keys = it.keys + keys } },
                                    contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(shelf, key = { it.uri.toString() }) { v ->
                                        WideCard(v, width = 200) { openPlayer(context, shelf, shelf.indexOf(v)) }
                                    }
                                }
                            }
                        }
                    }
                    if (movies.isNotEmpty()) {
                        item(key = "s-movies") {
                            Column {
                                ShelfTitle(stringResource(I18nR.string.au_video_tab_movies), onMore = { selected = HomeChip.Movies })
                                PosterShelf(movies.take(30), metas, onOpenGroup)
                            }
                        }
                    }
                    if (series.isNotEmpty()) {
                        item(key = "s-series") {
                            Column {
                                ShelfTitle(stringResource(I18nR.string.au_video_tab_series), onMore = { selected = HomeChip.Series })
                                PosterShelf(series.take(30), metas, onOpenGroup)
                            }
                        }
                    }
                    if (movies.isEmpty() && series.isEmpty() && recent.isEmpty()) {
                        item { VideoEmptyState(BaseR.drawable.movie_24px, stringResource(I18nR.string.au14_videoui_empty_title), empty, Modifier.heightIn(min = 320.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfTitle(text: String, onMore: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (onMore != null) TextButton(onClick = onMore) { Text(stringResource(I18nR.string.au14_videoui_more)) }
    }
}

/** The hero of the home: the video that was watched last, 16:9, with title, time left and a play button */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroCard(video: VideoItem, onPlay: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val selection = LocalVideoSelection.current
    val selected = video.uri.toString() in selection?.keys.orEmpty()
    val progress = remember(video.uri, libraryVersion.intValue) { ResumeStore.progress(context, video.uri) }
    val seen = remember(video.uri, libraryVersion.intValue) { ResumeStore.isWatched(context, video.uri) }
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(16f / 9f)
            .shadow(8.dp, shape).clip(shape).border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, shape)
            .pressScale(onClick = { if (selection?.keys?.isNotEmpty() == true) selection.toggle(video.uri.toString()) else onPlay() },
                onLongClick = { if (selection == null) menu = true else selection.toggle(video.uri.toString()) })
            .semantics { selectedSemantics = selected },
    ) {
        VideoThumb(video, Modifier.matchParentSize())
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.85f)))
            )
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp, 20.dp, 20.dp, 24.dp)) {
            Text(stringResource(I18nR.string.hc_continue_watching), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            Text(video.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onPlay, contentPadding = PaddingValues(start = 16.dp, end = 20.dp)) {
                    Icon(painterResource(BaseR.drawable.play_arrow_24px), contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(I18nR.string.hc_play))
                }
                if (progress in 0.02f..0.95f && video.durationMs > 0) {
                    Text(
                        stringResource(I18nR.string.au10_video_remaining, formatVideoDuration((video.durationMs * (1f - progress)).toLong())),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
        if (progress > 0.02f) {
            LinearProgressIndicator(
                progress = { progress.coerceAtMost(1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                trackColor = Color.White.copy(alpha = 0.25f),
            )
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { menu = true }, modifier = Modifier.background(Color.Black.copy(alpha = 0.7f), CircleShape)) { Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.au10_music_more), tint = Color.White) }
            VideoMenu(video, menu, seen) { menu = false }
        }
    }
}

@Composable
private fun PosterShelf(groups: List<VideoGroup>, metas: Map<String, VideoMeta?>, onOpen: (VideoGroup) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(groups, key = { metaKey(it) }) { g ->
            PosterCard(g, metas[metaKey(g)], Modifier.width(124.dp), onOpen)
        }
    }
}

/** A 2:3 poster with rating chip, watched badge and title; used by shelves and grids */
@Composable
internal fun PosterCard(g: VideoGroup, meta: VideoMeta?, modifier: Modifier, onOpen: (VideoGroup) -> Unit) {
    val context = LocalContext.current
    val watched = remember(g.items, libraryVersion.intValue) { g.items.isNotEmpty() && g.items.all { ResumeStore.isWatched(context, it.uri) } }
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.pressScale({ onOpen(g) })) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).shadow(4.dp, shape).clip(shape)) {
            if (meta?.posterUrl != null) {
                Poster(meta.posterUrl, Modifier.fillMaxSize()) { VideoThumb(g.items.first(), Modifier.fillMaxSize()) }
            } else {
                VideoThumb(g.items.first(), Modifier.fillMaxSize())
            }
            meta?.rating?.takeIf { it > 0 }?.let { ImageChip("★ %.1f".format(it), Modifier.align(Alignment.BottomStart).padding(8.dp)) }
            if (watched) WatchedBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        Text(
            meta?.title?.ifBlank { null } ?: g.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp),
        )
        Text(
            listOfNotNull(meta?.year?.ifBlank { null }, g.subtitle.takeIf { meta?.year.isNullOrBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

/** A 16:9 card with a progress bar, selection and an overflow menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WideCard(video: VideoItem, width: Int = 260, onClick: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val selection = LocalVideoSelection.current
    val selected = video.uri.toString() in selection?.keys.orEmpty()
    val progress = remember(video.uri, libraryVersion.intValue) { ResumeStore.progress(context, video.uri) }
    val seen = remember(video.uri, libraryVersion.intValue) { ResumeStore.isWatched(context, video.uri) }
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.width(width.dp).clickable {
        if (selection?.keys?.isNotEmpty() == true) selection.toggle(video.uri.toString()) else onClick()
    }.semantics {
        this.onLongClick(action = { if (selection == null) menu = true else selection.toggle(video.uri.toString()); true })
        selectedSemantics = selected
    }) {
        Box(Modifier.shadow(4.dp, shape).clip(shape)) {
            VideoThumb(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            if (selected) Box(Modifier.matchParentSize().border(3.dp, MaterialTheme.colorScheme.primary, shape))
            if (progress > 0.02f) {
                LinearProgressIndicator(
                    progress = { progress.coerceAtMost(1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                )
            }
            if (seen) WatchedBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }, modifier = Modifier.background(Color.Black.copy(alpha = 0.7f), CircleShape)) { Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.au10_music_more), tint = Color.White) }
                VideoMenu(video, menu, seen) { menu = false }
            }
        }
        Text(
            video.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp),
        )
        if (progress in 0.02f..0.95f && video.durationMs > 0) {
            Text(
                stringResource(I18nR.string.au10_video_remaining, formatVideoDuration((video.durationMs * (1f - progress)).toLong())),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}
