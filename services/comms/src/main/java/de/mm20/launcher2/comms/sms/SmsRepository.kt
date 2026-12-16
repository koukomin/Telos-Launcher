package de.mm20.launcher2.comms.sms

import android.content.Context
import android.telephony.SmsManager
import android.util.Log

class SmsRepository(private val context: Context) {

    /** [subId]: the SIM (subscription) that sends the message, -1 for the system default */
    @Suppress("DEPRECATION")
    fun sendSms(destinationAddress: String, text: String, subId: Int = -1, results: ((Int) -> Pair<ArrayList<android.app.PendingIntent>, ArrayList<android.app.PendingIntent>>)? = null): Boolean {
        try {
            val default: SmsManager? = context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
            val smsManager: SmsManager = (if (subId >= 0) runCatching { SmsManager.getSmsManagerForSubscriptionId(subId) }.getOrNull() else null)
                ?: default
                ?: return false

            // We divide the message if it's too long
            val parts = smsManager.divideMessage(text)
            val intents = results?.invoke(parts.size)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(destinationAddress, null, parts, intents?.first, intents?.second)
            } else {
                smsManager.sendTextMessage(destinationAddress, null, text, intents?.first?.firstOrNull(), intents?.second?.firstOrNull())
            }
            return true
        } catch (e: Exception) {
            Log.e("SmsRepository", "Failed to send SMS", e)
            return false
        }
    }
}
