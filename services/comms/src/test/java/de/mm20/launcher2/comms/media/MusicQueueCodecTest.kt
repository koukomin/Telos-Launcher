package de.mm20.launcher2.comms.media

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class MusicQueueCodecTest {
    @Test fun restoresEveryTrackBeyondTheOldLimitAndTheExactCurrentPosition() {
        val tracks = (0 until 2_001).map { i -> MusicQueueTrack("$i", "content://audio/$i", "Τραγούδι $i", "Artist", "Album", "") }
        val original = MusicQueueState(17, tracks, 1_501, 67_890, true, 2)
        val bytes = ByteArrayOutputStream().also { MusicQueueCodec.write(it, original) }.toByteArray()
        assertEquals(17L, MusicQueueCodec.readVersion(ByteArrayInputStream(bytes)))
        assertEquals(original, MusicQueueCodec.read(ByteArrayInputStream(bytes)))
    }

    @Test fun emptySnapshotSurvivesAsAnExplicitClear() {
        val original = MusicQueueState(18, emptyList(), -1, 0, false, 0)
        val bytes = ByteArrayOutputStream().also { MusicQueueCodec.write(it, original) }.toByteArray()
        assertEquals(original, MusicQueueCodec.read(ByteArrayInputStream(bytes)))
    }

    @Test fun invalidOrTruncatedSnapshotsAreRejected() {
        val track = MusicQueueTrack("1", "content://audio/1", "A", "B", "C", "")
        assertThrows(IllegalArgumentException::class.java) {
            MusicQueueCodec.write(ByteArrayOutputStream(), MusicQueueState(1, listOf(track), 1, 0, false, 0))
        }
        val bytes = ByteArrayOutputStream().also {
            MusicQueueCodec.write(it, MusicQueueState(1, listOf(track), 0, 0, false, 0))
        }.toByteArray()
        assertThrows(Exception::class.java) { MusicQueueCodec.read(ByteArrayInputStream(bytes.copyOf(bytes.size - 1))) }
        assertThrows(Exception::class.java) { MusicQueueCodec.read(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))) }
    }
}
