package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.model.RadioStation
import de.mm20.launcher2.comms.repository.RadioRepository
import de.mm20.launcher2.comms.tv.TvChannel
import de.mm20.launcher2.comms.tv.TvLibrary
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.telosTechCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import kotlin.collections.*
import kotlin.text.*

/**
 * Favorite Media Drawer Page (Swipe left in App Drawer):
 * Shows grouped favorites from Telos Media (Radio, TV, Music, YT Music) with logos/artwork
 * and direct one-tap playback launch.
 */
@Composable
fun FavoriteMediaDrawerPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val radioRepository: RadioRepository = koinInject()
    val tvLibrary: TvLibrary = koinInject()

    val radioFavorites by radioRepository.observeFavorites().collectAsStateWithLifecycle(emptyList())
    val tvFavorites by tvLibrary.observeFavorites().collectAsStateWithLifecycle(emptyList())

    val totalFavorites = radioFavorites.size + tvFavorites.size

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TelosCyberHeading {
                Text(
                    text = "FAVORITE MEDIA",
                    style = MaterialTheme.typography.titleLarge,
                    color = TelosCyber.NeonCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "$totalFavorites items",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (totalFavorites == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No favorite media channels or stations yet.\nAdd favorites in Telos Radio or TV to see them here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (radioFavorites.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(I18nR.string.au9_mediahub_space_radio),
                            style = MaterialTheme.typography.titleSmall,
                            color = TelosCyber.NeonOrange,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(radioFavorites, key = { "radio_${it.id}" }) { station ->
                        RadioFavoriteCard(station) {
                            val intent = Intent(context, de.mm20.launcher2.ui.settings.SettingsActivity::class.java).apply {
                                putExtra(de.mm20.launcher2.ui.settings.SettingsActivity.EXTRA_ROUTE, "media_hub")
                                putExtra("space", "radio")
                                putExtra("station_id", station.id)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }
                }

                if (tvFavorites.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(I18nR.string.au12_tvui_space_tv),
                            style = MaterialTheme.typography.titleSmall,
                            color = TelosCyber.NeonGreen,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                    items(tvFavorites, key = { "tv_${it.id}" }) { channel ->
                        TvFavoriteCard(channel) {
                            val intent = Intent(context, de.mm20.launcher2.ui.settings.SettingsActivity::class.java).apply {
                                putExtra(de.mm20.launcher2.ui.settings.SettingsActivity.EXTRA_ROUTE, "media_hub")
                                putExtra("space", "tv")
                                putExtra("channel_id", channel.id)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioFavoriteCard(station: RadioStation, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .telosTechCard(borderColor = TelosCyber.NeonOrange.copy(alpha = 0.5f), shape = shape)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val logo = station.faviconUrl.takeIf { it.isNotBlank() }
            if (logo != null) {
                AsyncImage(
                    model = logo,
                    contentDescription = station.name,
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(TelosCyber.NeonOrange.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(BaseR.drawable.ic_glyph_radio), contentDescription = null, tint = TelosCyber.NeonOrange)
                }
            }
            Text(
                text = station.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
            .telosTechCard(borderColor = TelosCyber.NeonGreen.copy(alpha = 0.5f), shape = shape)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val logo = channel.logoUrl.takeIf { it.isNotBlank() } ?: channel.displayLogoUrl.takeIf { it.isNotBlank() }
            if (logo != null) {
                AsyncImage(
                    model = logo,
                    contentDescription = channel.name,
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(TelosCyber.NeonGreen.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(BaseR.drawable.ic_glyph_tv), contentDescription = null, tint = TelosCyber.NeonGreen)
                }
            }
            Text(
                text = channel.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
