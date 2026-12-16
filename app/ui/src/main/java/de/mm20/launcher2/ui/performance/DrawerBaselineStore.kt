package de.mm20.launcher2.ui.performance

import android.content.SharedPreferences

internal data class DrawerBaseline(val frames: Int, val lateFrames: Int, val averageNanos: Long)

/** A single explicitly saved aggregate; no app names or individual frames are retained. */
internal class DrawerBaselineStore(private val preferences: SharedPreferences) {
    fun read(): DrawerBaseline? = runCatching {
        val frames = preferences.getInt("frames", 0)
        val late = preferences.getInt("late", -1)
        val average = preferences.getLong("average_nanos", 0)
        if (frames > 0 && late in 0..frames && average > 0) DrawerBaseline(frames, late, average) else null
    }.getOrNull()

    fun save(window: ScrollFramePolicy.Window): Boolean = runCatching {
        preferences.edit().putInt("frames", window.frames).putInt("late", window.lateFrames)
            .putLong("average_nanos", window.averageNanos).commit()
    }.getOrDefault(false)

    fun clear(): Boolean = runCatching { preferences.edit().clear().commit() }.getOrDefault(false)
}
