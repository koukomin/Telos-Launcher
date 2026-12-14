package de.mm20.launcher2.comms.sms

import java.security.MessageDigest

/** Use a digest rather than a 32-bit hash or a raw number as the conversation key. */
internal fun smsNotificationKey(address: String): String =
    MessageDigest.getInstance("SHA-256").digest(address.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
