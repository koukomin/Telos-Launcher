package de.mm20.launcher2.icons

import android.content.res.Resources
import de.mm20.launcher2.coroutines.TelosDispatchers
import de.mm20.launcher2.icons.compat.AdaptiveIconDrawableCompat
import de.mm20.launcher2.icons.compat.toLauncherIcon
import de.mm20.launcher2.icons.transformations.LauncherIconTransformation
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

internal suspend fun renderCalendarIcon(
    resources: Resources,
    resourceIds: IntArray,
    time: Long,
    themed: Boolean,
    transforms: () -> List<LauncherIconTransformation>,
    loadFallback: (Int) -> StaticLauncherIcon?,
): StaticLauncherIcon = withContext(TelosDispatchers.Icon) {
    val day = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).dayOfMonth
    val resId = resourceIds[day - 1]
    var icon = (AdaptiveIconDrawableCompat.from(resources, resId)?.toLauncherIcon(themed = themed)
        ?: loadFallback(resId))
        ?: return@withContext StaticLauncherIcon(
            foregroundLayer = TextLayer(day.toString()),
            backgroundLayer = ColorLayer(),
        )

    for (transformation in transforms()) {
        icon = transformation.transform(icon)
    }
    icon
}
