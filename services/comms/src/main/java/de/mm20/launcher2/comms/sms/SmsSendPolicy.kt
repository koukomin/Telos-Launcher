package de.mm20.launcher2.comms.sms

import android.content.Context
import android.provider.Telephony
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** INVARIANT: Never hand plaintext to an SMS sender after an encrypted send was requested. */
inline fun sendWithRequiredEncryption(
    requireEncryption: Boolean,
    encrypt: () -> String?,
    send: (String?) -> Boolean,
): Boolean {
    val wire = if (requireEncryption) {
        try {
            encrypt()?.takeIf { it.isNotBlank() } ?: return false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
    } else null
    return send(wire)
}

enum class ReplySendResult { SENT, DRAFT_REQUESTED, PREPARATION_FAILED, SEND_FAILED }

/** Send a user reply according to the current SMS encryption setting and peer. */
suspend fun sendReplySms(
    context: Context,
    settings: CommsSettings,
    address: String,
    text: String,
    quickPlainFallback: Boolean = false,
): ReplySendResult {
    return try {
        val protect = settings.smsE2eEnabled.first() && EncryptedSms.hasPeer(context, address)
        if (quickPlainFallback && !protect && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return if (QuickSms.openDraft(context, address, text)) ReplySendResult.DRAFT_REQUESTED else ReplySendResult.PREPARATION_FAILED
        }
        sendReplyWithPolicy(
            requireEncryption = protect,
            encrypt = { EncryptedSms.encrypt(context, address, text) },
            send = { wire ->
                if (quickPlainFallback && !protect) QuickSms.send(context, address, text)
                else SmsThreads.send(context, address, text, wire = wire)
            },
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ReplySendResult.PREPARATION_FAILED
    }
}

internal inline fun sendReplyWithPolicy(
    requireEncryption: Boolean,
    encrypt: () -> String?,
    send: (String?) -> Boolean,
): ReplySendResult {
    var attempted = false
    val sent = sendWithRequiredEncryption(requireEncryption, encrypt) { wire ->
        attempted = true
        try {
            send(wire)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
    return when {
        sent -> ReplySendResult.SENT
        attempted -> ReplySendResult.SEND_FAILED
        else -> ReplySendResult.PREPARATION_FAILED
    }
}

/** The transport creates its own failed entry; only a preflight failure needs one here. */
internal fun recordUnsentReply(context: Context, address: String, text: String, result: ReplySendResult) {
    if (result != ReplySendResult.PREPARATION_FAILED) return
    SmsStore.insertOutgoing(context, address, text)?.let {
        SmsStore.setType(context, it, Telephony.Sms.MESSAGE_TYPE_FAILED)
    }
}
