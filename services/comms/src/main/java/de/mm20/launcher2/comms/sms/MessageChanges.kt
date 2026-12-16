package de.mm20.launcher2.comms.sms

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge

internal object LocalMessageChanges {
    val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun changed() { events.tryEmit(Unit) }
}

/** Observes Android and the private outgoing store without retaining an Activity. */
@OptIn(ExperimentalCoroutinesApi::class)
fun observeMessageChanges(context: Context): Flow<Unit> = merge(LocalMessageChanges.events, callbackFlow {
    val resolver = context.applicationContext.contentResolver
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { trySend(Unit) }
        override fun onChange(selfChange: Boolean, uri: Uri?) { trySend(Unit) }
    }
    for (uri in listOf(Telephony.Sms.CONTENT_URI, Telephony.Mms.CONTENT_URI, Uri.parse("content://mms-sms"))) {
        try { resolver.registerContentObserver(uri, true, observer) }
        catch (_: SecurityException) { /* Other stores can still notify. */ }
    }
    awaitClose { resolver.unregisterContentObserver(observer) }
}).conflate()
