package de.mm20.launcher2.base

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserPackageCacheTest {
    @Test
    fun retainsInstalledCachedBrowserWhenDisabledAndDropsOwnOrUninstalledPackage() {
        assertEquals(
            setOf("browser.active", "browser.frozen"),
            mergeBrowserPackages(
                "app.telos", listOf("app.telos", "browser.active"),
                setOf("browser.frozen", "browser.gone"),
            ) { it == "browser.frozen" },
        )
    }
}
