package de.mm20.launcher2.comms.sms

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.TelephonyManager
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * "Reply with a message" when declining a call: the phone app hands over the number and the text.
 * A default SMS app has to offer this service.
 */
class RespondViaMessageService : Service(), KoinComponent {
    private val settings: CommsSettings by inject()
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val number = intent.data?.schemeSpecificPart?.substringBefore('?')?.takeIf { it.isNotBlank() }
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (number != null && !text.isNullOrBlank()) {
                containedScope(Dispatchers.IO).launch {
                    try {
                        val result = sendReplySms(this@RespondViaMessageService, settings, number, text)
                        if (result != ReplySendResult.SENT) {
                            recordUnsentReply(this@RespondViaMessageService, number, text, result)
                            SmsNotifier.show(this@RespondViaMessageService, number, SmsText.get(this@RespondViaMessageService, "hc_messages", "Messages"), SmsText.get(this@RespondViaMessageService, "hc_the_message_could_not_be_sent", "The message could not be sent."))
                        }
                    } finally { stopSelfResult(startId) }
                }
                return START_NOT_STICKY
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
