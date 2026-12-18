package de.mm20.launcher2.ui.media.photos

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import de.mm20.launcher2.ui.component.VirtualAppBlur
import de.mm20.launcher2.ui.component.virtualAppElevated
import de.mm20.launcher2.ui.component.virtualAppGlass

internal fun canBlurViewerPhoto(apiLevel: Int, scheme: String?): Boolean =
    apiLevel >= 31 && (scheme == "content" || scheme == "file")

@Composable
fun ViewerTopChrome(
    blur: VirtualAppBlur,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val glass = virtualAppElevated()
    Row(
        modifier = modifier.fillMaxWidth().virtualAppGlass(blur, glass).statusBarsPadding().padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun ViewerPillBar(
    blur: VirtualAppBlur,
    modifier: Modifier = Modifier,
    photoBackdrop: Uri? = null,
    navigation: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val glass = virtualAppElevated()
    val canBlur = canBlurViewerPhoto(Build.VERSION.SDK_INT, photoBackdrop?.scheme)
    val foreground = if (canBlur) Color.White else contentColorFor(glass).let {
        if (it == Color.Unspecified) MaterialTheme.colorScheme.onSurface else it
    }
    Box(
        modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(28.dp))
            .then(if (canBlur) Modifier.background(Color.Black) else Modifier.virtualAppGlass(blur, glass)),
    ) {
        if (canBlur) {
            val context = LocalContext.current
            val request = remember(context, photoBackdrop) {
                ImageRequest.Builder(context).data(photoBackdrop).size(192)
                    .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(24.dp),
            )
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.62f)))
        }
        CompositionLocalProvider(LocalContentColor provides foreground) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .then(if (navigation) Modifier.selectableGroup() else Modifier)
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Composable
fun viewerScrim(): Color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f)
