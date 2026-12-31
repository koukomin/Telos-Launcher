package de.mm20.launcher2.ui.component

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import de.mm20.launcher2.base.R as BaseR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared bounded LRU cache for installed-package launcher icons so scrolling package lists
 * (Firewall, Store, Freeze, System Apps, AppOps) avoid redundant `PackageManager` IPC and
 * bitmap allocations.
 */
object TelosPackageIconCache {
    private val cache = LruCache<String, ImageBitmap>(128)

    fun peek(packageName: String, sizePx: Int = 96): ImageBitmap? =
        synchronized(cache) { cache.get("$packageName@$sizePx") }

    suspend fun load(context: Context, packageName: String, sizePx: Int = 96): ImageBitmap? {
        if (packageName.isBlank()) return null
        val key = "$packageName@$sizePx"
        peek(packageName, sizePx)?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager
                    .getApplicationIcon(packageName)
                    .toBitmap(sizePx, sizePx)
                    .asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            synchronized(cache) { cache.put(key, loaded) }
        }
        return loaded
    }

    fun clear() {
        synchronized(cache) { cache.evictAll() }
    }
}

/**
 * Shared async, LRU-cached installed app icon composable.
 */
@Composable
fun TelosInstalledAppIcon(
    packageName: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    sizePx: Int = 96,
) {
    val context = LocalContext.current
    val cached = if (packageName.isNullOrBlank()) null else TelosPackageIconCache.peek(packageName, sizePx)
    val bitmap by produceState(initialValue = cached, packageName, sizePx) {
        if (packageName.isNullOrBlank()) {
            value = null
        } else if (value == null) {
            value = TelosPackageIconCache.load(context, packageName, sizePx)
        }
    }
    val img = bitmap
    if (img != null) {
        Image(bitmap = img, contentDescription = null, modifier = modifier.size(size))
    } else {
        Icon(
            painter = painterResource(BaseR.drawable.apps_24px),
            contentDescription = null,
            modifier = modifier.size(size),
        )
    }
}

/**
 * Canonical package-management list row enforcing `>= 56.dp` minimum height, large-font wrapping
 * safety, LRU-cached app icons, and consistent horizontal rhythm across Apps/System/Network hubs.
 */
@Composable
fun TelosPackageListRow(
    packageName: String,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconSize: Dp = 40.dp,
    onClick: (() -> Unit)? = null,
    badges: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TelosInstalledAppIcon(packageName = packageName, size = iconSize)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badges != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = badges,
                )
            }
        }
        if (trailing != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}
