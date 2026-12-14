package de.mm20.launcher2.comms.media

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class MusicHistoryTest {
    @Test fun asynchronousPlaysArePersistedInOrderAndNotifyObservers() {
        val context = RuntimeEnvironment.getApplication().applicationContext
        context.getSharedPreferences("telos_music_history", Context.MODE_PRIVATE).edit().clear().commit()
        val initial = MusicHistory.changes.value
        MusicHistory.recordAsync(context, 1)
        MusicHistory.recordAsync(context, 1)
        MusicHistory.recordAsync(context, 2)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (MusicHistory.changes.value < initial + 3 && System.nanoTime() < deadline) Thread.sleep(10)
        assertEquals(initial + 3, MusicHistory.changes.value)
        val saved = MusicHistory.load(context)
        assertEquals(2, saved[1]?.count)
        assertEquals(1, saved[2]?.count)
    }
}
