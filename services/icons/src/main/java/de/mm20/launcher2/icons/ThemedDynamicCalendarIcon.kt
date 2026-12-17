package de.mm20.launcher2.icons

import android.content.res.Resources
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.res.ResourcesCompat
import de.mm20.launcher2.icons.transformations.LauncherIconTransformation

internal class ThemedDynamicCalendarIcon(
    val resources: Resources,
    val resourceIds: IntArray,
    private var transformations: List<LauncherIconTransformation> = emptyList(),
) : DynamicLauncherIcon, TransformableDynamicLauncherIcon {
    override suspend fun getIcon(time: Long): StaticLauncherIcon =
        renderCalendarIcon(resources, resourceIds, time, themed = true, transforms = { transformations }) { resId ->
            val drawable = try {
                ResourcesCompat.getDrawable(resources, resId, null)
            } catch (e: Resources.NotFoundException) {
                null
            }
            when (drawable) {
                is AdaptiveIconDrawable -> StaticLauncherIcon(
                    foregroundLayer = TintedIconLayer(icon = drawable.foreground, scale = 1.5f),
                    backgroundLayer = ColorLayer(),
                )

                null -> null
                else -> StaticLauncherIcon(
                    foregroundLayer = TintedIconLayer(icon = drawable, scale = 0.65f),
                    backgroundLayer = ColorLayer(),
                )
            }
        }

    override fun setTransformations(transformations: List<LauncherIconTransformation>) {
        this.transformations = transformations
    }
}
