package de.mm20.launcher2.ui.media.youtube

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Keep a shared connection attempt alive when just one caller stops waiting for it. */
internal class YouTubeConnectionGate<T>(private val scope: CoroutineScope) {
    private val lock = Any()
    private var current: Deferred<T>? = null

    suspend fun get(create: suspend () -> T): T {
        val task = synchronized(lock) {
            current ?: scope.async(start = CoroutineStart.LAZY) { create() }.also { created ->
                current = created
                created.invokeOnCompletion {
                    synchronized(lock) { if (current === created) current = null }
                }
            }
        }
        return task.await()
    }
}

/** Resolving the stream and connecting the player are independent. */
internal suspend fun <Stream, Controller> prepareYouTubePlayback(
    resolve: suspend () -> Stream,
    connect: suspend () -> Controller,
): Pair<Stream, Controller> = coroutineScope {
    val connection = async { connect() }
    val stream = resolve()
    stream to connection.await()
}
