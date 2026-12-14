package de.mm20.launcher2.comms.media

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

internal data class MusicQueueTrack(
    val id: String, val uri: String, val title: String, val artist: String, val album: String, val art: String,
)

internal data class MusicQueueState(
    val version: Long, val tracks: List<MusicQueueTrack>, val currentIndex: Int,
    val position: Long, val shuffle: Boolean, val repeat: Int,
)

/** A streaming format: no queue-length cap and no whole-file JSON allocation. */
internal object MusicQueueCodec {
    private const val MAGIC = 0x544D5155
    private const val FORMAT = 1
    private const val MAX_FIELD_BYTES = 2_000_000

    // INVARIANT: A persisted position must always refer to its original track.
    fun write(output: OutputStream, state: MusicQueueState) {
        validate(state)
        val data = DataOutputStream(BufferedOutputStream(output))
        data.writeInt(MAGIC)
        data.writeInt(FORMAT)
        data.writeLong(state.version)
        data.writeInt(state.tracks.size)
        data.writeInt(state.currentIndex)
        data.writeLong(state.position)
        data.writeBoolean(state.shuffle)
        data.writeInt(state.repeat)
        state.tracks.forEach { track ->
            listOf(track.id, track.uri, track.title, track.artist, track.album, track.art).forEach { field ->
                val bytes = field.toByteArray(Charsets.UTF_8)
                require(bytes.size <= MAX_FIELD_BYTES)
                data.writeInt(bytes.size)
                data.write(bytes)
            }
        }
        data.flush()
    }

    fun read(input: InputStream): MusicQueueState {
        val data = DataInputStream(BufferedInputStream(input))
        val version = readHeader(data)
        val count = data.readInt()
        val current = data.readInt()
        val position = data.readLong()
        val shuffle = data.readBoolean()
        val repeatMode = data.readInt()
        require(count >= 0 && version >= 0 && position >= 0)
        require(if (count == 0) current == -1 else current in 0 until count)
        fun field(): String {
            val length = data.readInt()
            require(length in 0..MAX_FIELD_BYTES)
            return ByteArray(length).also(data::readFully).toString(Charsets.UTF_8)
        }
        val tracks = ArrayList<MusicQueueTrack>()
        repeat(count) { tracks.add(MusicQueueTrack(field(), field(), field(), field(), field(), field())) }
        return MusicQueueState(version, tracks, current, position, shuffle, repeatMode).also(::validate)
    }

    fun readVersion(input: InputStream): Long = readHeader(DataInputStream(BufferedInputStream(input)))

    private fun readHeader(data: DataInputStream): Long {
        require(data.readInt() == MAGIC && data.readInt() == FORMAT)
        return data.readLong().also { require(it >= 0) }
    }

    private fun validate(state: MusicQueueState) {
        require(state.version >= 0 && state.position >= 0 && state.repeat in 0..2)
        require(if (state.tracks.isEmpty()) state.currentIndex == -1 else state.currentIndex in state.tracks.indices)
        require(state.tracks.all { it.uri.isNotBlank() })
    }
}
