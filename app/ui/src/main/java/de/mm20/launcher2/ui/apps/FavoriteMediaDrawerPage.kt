package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.i18n.R as I18nR

import android.content.Intent
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.comms.model.RadioStation
import de.mm20.launcher2.comms.repository.RadioRepository
import de.mm20.launcher2.comms.tv.TvChannel
import de.mm20.launcher2.comms.tv.TvLibrary
import de.mm20.launcher2.comms.tv.TvPlayerController
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.ui.comms.RadioViewModel
import de.mm20.launcher2.ui.comms.radio.RadioLogo
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.media.tv.TvLogo
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.ui.media.hub.MediaSpace
import de.mm20.launcher2.ui.media.hub.accentColor
import de.mm20.launcher2.ui.media.hub.canUseMediaSource
import de.mm20.launcher2.ui.media.youtube.YouTubeNoticePreferences
import de.mm20.launcher2.ui.media.youtube.YouTubeViewModel
import org.koin.compose.koinInject
import kotlin.collections.*
import kotlin.text.*

/**
 * Favorite Media Drawer Page (Swipe left in App Drawer):
 * Shows grouped favorites from Telos Media (Radio, TV, Music, YT Music) with logos/artwork
 * and direct one-tap playback launch.
 */
@Composable
fun FavoriteMediaDrawerPage(
    modifier: Modifier = Modifier,
    onBackToDrawer: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val radioRepository: RadioRepository = koinInject()
    val tvLibrary: TvLibrary = koinInject()
    val tvPlayer: TvPlayerController = koinInject()
    val radioPlayer: RadioViewModel = viewModel()
    LaunchedEffect(context) { radioPlayer.initialize(context.applicationContext) }

    val radioFavorites by radioRepository.observeFavorites().collectAsStateWithLifecycle(emptyList())
    val tvFavorites by tvLibrary.observeFavorites().collectAsStateWithLifecycle(emptyList())

    val locks: AppLockSettings = koinInject()
    val enabled by remember(locks) { locks.enabled }.collectAsStateWithLifecycle(null)
    val tabs by remember(locks) { locks.lockedVirtualAppTabs }.collectAsStateWithLifecycle(null)
    val apps by remember(locks) { locks.lockedVirtualApps }.collectAsStateWithLifecycle(null)
    // The local playlist store is shared by video and music. Both sources must be visible.
    val canShowLibrary = canUseMediaSource(enabled, tabs, apps, "media_youtube_music", "telos_youtube_music_app") &&
        canUseMediaSource(enabled, tabs, apps, "media_youtube", "telos_youtube_app") &&
        canUseMediaSource(enabled, tabs, apps, "media", "telos_media_app") &&
        remember(context) { YouTubeNoticePreferences(context) }.seen(true)
    val youtube = if (canShowLibrary) viewModel<YouTubeViewModel>(key = "drawer-youtube") else null
    val playlists = youtube?.library?.playlists?.collectAsStateWithLifecycle()?.value.orEmpty()
        .filterValues { it.isNotEmpty() }
    val songs = youtube?.library?.favorites?.collectAsStateWithLifecycle()?.value.orEmpty()
    val totalFavorites = radioFavorites.size + tvFavorites.size + playlists.size + songs.size

    val consumeVerticalScroll = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPostScroll(
                consumed: androidx.compose.ui.geometry.Offset,
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset = androidx.compose.ui.geometry.Offset(0f, available.y)

            override suspend fun onPostFling(
                consumed: androidx.compose.ui.unit.Velocity,
                available: androidx.compose.ui.unit.Velocity,
            ): androidx.compose.ui.unit.Velocity = androidx.compose.ui.unit.Velocity(0f, available.y)
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBackToDrawer != null) {
                IconButton(onClick = onBackToDrawer, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(de.mm20.launcher2.base.R.drawable.arrow_back_24px),
                        contentDescription = stringResource(I18nR.string.hc_back),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            TelosCyberHeading {
                Text(
                    text = stringResource(I18nR.string.hc_favorites),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = stringResource(I18nR.string.au_viewer_items, totalFavorites),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        if (totalFavorites == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(I18nR.string.au14_tvhome_empty_favorites_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(116.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(consumeVerticalScroll),
            ) {
                if (youtube != null && (playlists.isNotEmpty() || songs.isNotEmpty())) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            Text(
                                stringResource(I18nR.string.telos_youtube_music_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MediaSpace.Music.accentColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (youtube.resolving.collectAsStateWithLifecycle().value) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            youtube.message.collectAsStateWithLifecycle().value?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                    items(playlists.keys.toList(), key = { "playlist_$it" }) { name ->
                        val tracks = playlists.getValue(name)
                        Card(
                            onClick = { youtube.play(context, tracks.first(), true, tracks) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(
                                    stringResource(I18nR.string.au_viewer_items, tracks.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    items(songs.distinctBy { it.url }, key = { "song_${it.url}" }) { song ->
                        Card(
                            onClick = { youtube.play(context, song, true, songs) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Text(song.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(song.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (radioFavorites.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(I18nR.string.au9_mediahub_space_radio),
                            style = MaterialTheme.typography.titleSmall,
                            color = MediaSpace.Radio.accentColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(radioFavorites, key = { "radio_${it.id}" }) { station ->
                        RadioFavoriteCard(station) { radioPlayer.toggleStation(station) }
                    }
                }

                if (tvFavorites.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(I18nR.string.au12_tvui_space_tv),
                            style = MaterialTheme.typography.titleSmall,
                            color = MediaSpace.Tv.accentColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                    items(tvFavorites, key = { "tv_${it.id}" }) { channel ->
                        TvFavoriteCard(channel) {
                            tvPlayer.play(channel, tvFavorites)
                            context.startActivity(favoriteTvIntent(context, channel.id))
                        }
                    }
                }
            }
        }
    }
}

// INVARIANT: The player starts the channel; the shared route opens Telos Media on its TV space.
internal fun favoriteTvIntent(context: Context, channelId: String): Intent =
    Intent().setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME).apply {
        putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_MEDIA)
        putExtra(SettingsDeepLinkContract.EXTRA_MEDIA_SPACE, "tv")
        putExtra(SettingsDeepLinkContract.EXTRA_MEDIA_CHANNEL, channelId)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

@Composable
private fun RadioFavoriteCard(station: RadioStation, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .telosTechCard(borderColor = MediaSpace.Radio.accentColor.copy(alpha = 0.5f), shape = shape)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioLogo(station, modifier = Modifier.size(48.dp), corner = 24.dp, pad = 6.dp)
            Text(
                text = station.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun TvFavoriteCard(channel: TvChannel, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .telosTechCard(borderColor = MediaSpace.Tv.accentColor.copy(alpha = 0.5f), shape = shape)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvLogo(channel, modifier = Modifier.size(48.dp), corner = 24.dp, plate = false)
            Text(
                text = channel.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
