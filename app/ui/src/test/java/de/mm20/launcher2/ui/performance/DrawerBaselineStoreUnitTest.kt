package de.mm20.launcher2.ui.performance

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerBaselineStoreUnitTest {
    @Test fun oneAggregatePersistsAcrossStoreInstancesAndCanBeRemoved() {
        val values = mutableMapOf<String, Any>()
        val prefs = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getInt", "getLong" -> values[args[0] as String] ?: args[1]
                "edit" -> {
                    val pending = mutableMapOf<String, Any>()
                    var clear = false
                    Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader,
                        arrayOf(SharedPreferences.Editor::class.java)) { proxy, edit, fields ->
                        when (edit.name) {
                            "putInt", "putLong" -> { pending[fields[0] as String] = fields[1]; proxy }
                            "clear" -> { clear = true; proxy }
                            "commit" -> { if (clear) values.clear(); values.putAll(pending); true }
                            else -> error("Unexpected editor method ${edit.name}")
                        }
                    }
                }
                else -> error("Unexpected preferences method ${method.name}")
            }
        } as SharedPreferences
        val first = DrawerBaselineStore(prefs)
        assertNull(first.read())
        values["frames"] = 60
        values["late"] = 12
        values["average_nanos"] = 18_000_000L
        assertEquals(DrawerBaseline(60, 12, 18_000_000), first.read()) // old saved data
        assertTrue(first.save(ScrollFramePolicy.Window(60, 12, 18_000_000, false, 25_000_000, 3)))
        val second = DrawerBaselineStore(prefs)
        assertEquals(DrawerBaseline(60, 12, 18_000_000, 25_000_000, 3), second.read())
        values["late"] = 61
        assertNull(second.read())
        values["frames"] = "corrupt"
        assertNull(second.read())
        assertTrue(second.clear())
        assertNull(first.read())
    }
}
