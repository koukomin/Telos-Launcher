package de.mm20.launcher2.ui.performance

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerBaselineStoreTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("drawer_baseline_test", Context.MODE_PRIVATE)

    @After fun cleanUp() { prefs.edit().clear().commit() }

    @Test fun baselineSurvivesRecreationAndCanBeCleared() {
        val store = DrawerBaselineStore(prefs)
        assertTrue(store.clear())
        assertNull(store.read())
        assertTrue(store.save(ScrollFramePolicy.Window(60, 17, 20_000_000, true, 30_000_000, 2)))
        val restored = DrawerBaselineStore(prefs)
        assertEquals(DrawerBaseline(60, 17, 20_000_000, 30_000_000, 2), restored.read())
        assertTrue(restored.clear())
        assertNull(DrawerBaselineStore(prefs).read())
    }
}
