package de.mm20.launcher2.ui.media

import org.junit.Test

class VideoWallpaperActionTest {
    @Test fun onlyLocalSources() {
        check(localWallpaperSource("content"))
        check(localWallpaperSource("file"))
        for (scheme in listOf("https", "rem", "vault", "smb", null)) check(!localWallpaperSource(scheme))
    }
}
