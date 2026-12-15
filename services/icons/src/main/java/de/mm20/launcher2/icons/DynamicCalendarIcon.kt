package de.mm20.launcher2.icons

import android.content.res.Resources
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.res.ResourcesCompat
import de.mm20.launcher2.icons.compat.AdaptiveIconDrawableCompat
import de.mm20.launcher2.icons.compat.toLauncherIcon
import de.mm20.launcher2.icons.transformations.LauncherIconTransformation

internal class DynamicCalendarIcon(
    val resources: Resources,
    val resourceIds: IntArray,
    val isThemed: Boolean = false,
    private var transformations: List<LauncherIconTransformation> = emptyList(),
) : DynamicLauncherIcon, TransformableDynamicLauncherIcon {

    init {
        if (resourceIds.size < 31) throw IllegalArgumentException("DynamicCalendarIcon resourceIds must at least have 31 items")
    }

    override suspend fun getIcon(time: Long): StaticLauncherIcon =
        renderCalendarIcon(resources, resourceIds, time, themed = isThemed, transforms = { transformations }) { resId ->
            try {
                when (val drawable = ResourcesCompat.getDrawable(resources, resId, null)) {
                    is AdaptiveIconDrawable ->
                        AdaptiveIconDrawableCompat.from(drawable).toLauncherIcon(themed = isThemed)

                    null -> null
                    else -> StaticLauncherIcon(
                        foregroundLayer = StaticIconLayer(icon = drawable, scale = 1f),
                        backgroundLayer = TransparentLayer,
                    )
                }
            } catch (e: Resources.NotFoundException) {
                null
            }
        }

    override fun setTransformations(transformations: List<LauncherIconTransformation>) {
        this.transformations = transformations
    }
}
