package de.mm20.launcher2.ui.desktopmode

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopStartCategoryTest {

    @Test
    fun systemAppsAlwaysLandInSystem() {
        assertEquals(
            DesktopStartCategory.System,
            desktopStartCategory(ApplicationInfo.CATEGORY_SOCIAL, isSystem = true),
        )
        assertEquals(
            DesktopStartCategory.System,
            desktopStartCategory(ApplicationInfo.CATEGORY_UNDEFINED, isSystem = true),
        )
    }

    @Test
    fun declaredCategoriesMapToBuckets() {
        assertEquals(
            DesktopStartCategory.Comms,
            desktopStartCategory(ApplicationInfo.CATEGORY_SOCIAL, isSystem = false),
        )
        for (category in listOf(
            ApplicationInfo.CATEGORY_AUDIO,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_IMAGE,
            ApplicationInfo.CATEGORY_GAME,
        )) {
            assertEquals(
                DesktopStartCategory.Media,
                desktopStartCategory(category, isSystem = false),
            )
        }
    }

    @Test
    fun undeclaredAndProductivityAppsLandInTools() {
        assertEquals(
            DesktopStartCategory.Tools,
            desktopStartCategory(ApplicationInfo.CATEGORY_UNDEFINED, isSystem = false),
        )
        assertEquals(
            DesktopStartCategory.Tools,
            desktopStartCategory(ApplicationInfo.CATEGORY_PRODUCTIVITY, isSystem = false),
        )
        assertEquals(
            DesktopStartCategory.Tools,
            desktopStartCategory(ApplicationInfo.CATEGORY_MAPS, isSystem = false),
        )
    }
}
