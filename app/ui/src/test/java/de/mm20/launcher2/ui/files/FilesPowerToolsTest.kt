package de.mm20.launcher2.ui.files

import org.junit.Assert.assertEquals
import org.junit.Test

class FilesPowerToolsTest {

    @Test
    fun previewBatchRename_preservesExtensionAndAppliesPattern() {
        val previews = FilesPowerTools.previewBatchRename(
            names = listOf("IMG_001.jpg", "IMG_002.jpg"),
            prefix = "Trip_",
            find = "IMG_",
            replace = "Photo_",
            appendIndex = true,
            startIndex = 1,
        )
        assertEquals("Trip_Photo_001_1.jpg", previews[0].renamed)
        assertEquals("Trip_Photo_002_2.jpg", previews[1].renamed)
    }
}
