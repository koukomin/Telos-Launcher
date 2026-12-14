package de.mm20.launcher2.comms.sms

import kotlinx.coroutines.CancellationException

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
