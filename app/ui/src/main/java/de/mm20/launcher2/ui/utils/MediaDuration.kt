package de.mm20.launcher2.ui.utils

internal fun formatRecordingDuration(ms: Long): String =
    formatElapsedTime(ms / 1000, minuteFormat = "%02d:%02d")

internal fun formatVideoDuration(ms: Long): String =
    formatElapsedTime((ms / 1000).coerceAtLeast(0), minuteFormat = "%d:%02d")

private fun formatElapsedTime(totalSeconds: Long, minuteFormat: String): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else minuteFormat.format(minutes, seconds)
}
