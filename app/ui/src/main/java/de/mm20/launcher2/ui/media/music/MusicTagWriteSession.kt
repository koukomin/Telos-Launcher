package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.comms.media.TagEditor

/** A write stays bound to the song for which the editor was opened. */
internal sealed interface MusicTagWrite {
    val target: String

    data class Tags(override val target: String, val tags: TagEditor.Tags) : MusicTagWrite
    data class Cover(override val target: String, val image: String) : MusicTagWrite
}

/** Kept in the view model while Android's picker or write permission dialog is open. */
internal class MusicTagWriteSession {
    private var coverTarget: String? = null
    private var pendingWrite: MusicTagWrite? = null

    fun beginCoverPick(target: String) { coverTarget = target }

    fun finishCoverPick(image: String?): MusicTagWrite.Cover? {
        val target = coverTarget
        coverTarget = null
        return if (target != null && image != null) MusicTagWrite.Cover(target, image) else null
    }

    fun beginPermission(write: MusicTagWrite) { pendingWrite = write }

    fun finishPermission(granted: Boolean): MusicTagWrite? {
        val write = pendingWrite
        pendingWrite = null
        return write.takeIf { granted }
    }
}
