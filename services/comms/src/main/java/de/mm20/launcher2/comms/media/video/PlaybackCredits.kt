package de.mm20.launcher2.comms.media.video

import java.util.Locale

data class VideoChapter(val title: String, val startMs: Long, val endMs: Long)

data class CreditsSkip(val targetMs: Long, val markedCredits: Boolean)

/** Prefer an explicit final credits chapter; the unmarked fallback is manual "Skip to end". */
object PlaybackCredits {
    private val creditNames = setOf(
        "credits", "end credits", "ending credits", "closing credits", "outro",
        "τίτλοι τέλους", "abspann", "générique de fin", "créditos finales",
        "crediti finali", "créditos finais",
    )

    fun action(
        durationMs: Long,
        positionMs: Long,
        seekable: Boolean,
        chapters: Collection<VideoChapter> = emptyList(),
    ): CreditsSkip? {
        if (!seekable || durationMs < 60_000L || positionMs !in 0 until durationMs - 1_000L) return null
        val credits = chapters.asSequence()
            .filter { it.startMs in (durationMs - durationMs / 4) until durationMs }
            .filter { it.title.trim().lowercase(Locale.ROOT) in creditNames }
            .sortedBy { it.startMs }
            .firstOrNull()
        if (credits != null) {
            // A chapter boundary can be followed by a mid/post-credits scene. Keep that scene.
            val nextStart = chapters.asSequence().map { it.startMs }
                .filter { it in (credits.startMs + 1) until durationMs }.minOrNull()
            val end = listOfNotNull(
                nextStart,
                credits.endMs.takeIf { it in (credits.startMs + 1)..durationMs },
            ).minOrNull() ?: durationMs
            return CreditsSkip(end, markedCredits = true).takeIf {
                positionMs in credits.startMs until (end - 1_000L)
            }
        }
        val tail = (durationMs / 10).coerceAtMost(180_000L)
        return CreditsSkip(durationMs, markedCredits = false).takeIf { positionMs >= durationMs - tail }
    }
}
