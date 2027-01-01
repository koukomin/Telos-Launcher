package de.mm20.launcher2.comms.sms

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.comms.privacy.HiddenContacts
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.flow.first

/** The notification for a received message. As the default SMS app Telos has to show it. */
object SmsNotifier {
    private const val CHANNEL = "telos_messages"

    suspend fun incoming(context: Context, settings: CommsSettings, address: String, text: String) {
        // A muted conversation is stored and shown as unread, but never notified or popped up.
        if (MutedConversations.isMuted(context, address)) return
        val hidden = runCatching { HiddenContacts.matches(address, settings.hiddenNumbers.first()) }.getOrDefault(false)
        val snap = runCatching { settings.snapshot.first() }.getOrNull()
        val title = if (hidden) {
            if (snap?.hiddenNotifDisguised == true) snap.hiddenNotifTitle
            else SmsText.get(context, "hc_new_message", "New message")
        } else (SmsThreads.displayName(context, address) ?: address)

        val isSmishing = isSuspiciousSmishingText(text)
        val notifText = if (hidden) {
            if (snap?.hiddenNotifDisguised == true) snap.hiddenNotifText else ""
        } else if (isSmishing) {
            "⚠️ " + SmsText.get(context, "messages_suspicious_link", "[Suspicious link]") + " " + text
        } else text

        show(context, address, title, notifText)
        if (!hidden && settings.smsPopupReply.first()) {
            runCatching {
                context.startActivity(
                    Intent().setClassName(context.packageName, "de.mm20.launcher2.ui.comms.SmsPopupActivity")
                        .putExtra("address", address)
                        .putExtra("title", title)
                        .putExtra("text", text)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                )
            }
        }
    }

    fun show(context: Context, address: String, title: String, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, SmsText.get(context, "hc_messages", "Messages"), NotificationManager.IMPORTANCE_HIGH))
        val key = smsNotificationKey(address)
        val conversation = Uri.Builder().scheme("telos-sms-notification").authority("conversation").appendPath(key).build()
        val open = PendingIntent.getActivity(
            context, address.hashCode(),
            Intent().setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                .setData(conversation)
                .putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_COMMS)
                .putExtra(SettingsDeepLinkContract.EXTRA_COMMS_TAB, "messages")
                // Tapping the notification opens this conversation, not just the list.
                .putExtra(SettingsDeepLinkContract.EXTRA_DIAL_NUMBER, address)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val reply = PendingIntent.getBroadcast(
            context, address.hashCode() + 1,
            Intent(context, SmsNotifActionReceiver::class.java)
                .setAction(SmsNotifActionReceiver.REPLY)
                .setData(conversation)
                .putExtra("address", address),
            flags,
        )
        val markRead = PendingIntent.getBroadcast(
            context, address.hashCode() + 2,
            Intent(context, SmsNotifActionReceiver::class.java)
                .setAction(SmsNotifActionReceiver.READ)
                .setData(conversation)
                .putExtra("address", address),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val speak = PendingIntent.getBroadcast(
            context, address.hashCode() + 3,
            Intent(context, SmsNotifActionReceiver::class.java)
                .setAction(SmsNotifActionReceiver.SPEAK)
                .setData(conversation)
                .putExtra("address", address)
                .putExtra("text", text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val remote = android.app.RemoteInput.Builder("reply").setLabel(SmsText.get(context, "hc_message", "Message")).build()
        // Replace this conversation's notification from releases that used untagged hash IDs.
        dismissLegacy(nm, address)
        nm.notify(
            key, 0,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(
                    de.mm20.launcher2.search.VirtualAppAppearance.glyph("telos_messages_app")
                        ?: de.mm20.launcher2.base.R.drawable.sms_24px,
                )
                .apply {
                    de.mm20.launcher2.search.VirtualAppAppearance.largeIcon(context, "telos_messages_app")
                        ?.let { setLargeIcon(it) }
                }
                .setContentTitle(title)
                .apply {
                    if (text.isNotBlank()) {
                        setContentText(text)
                        setStyle(Notification.BigTextStyle().bigText(text))
                    }
                }
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setFullScreenIntent(open, true)
                .addAction(
                    Notification.Action.Builder(null, SmsText.get(context, "hc_send", "Reply"), reply)
                        .addRemoteInput(remote)
                        .build(),
                )
                .addAction(Notification.Action.Builder(null, SmsText.get(context, "comms_mark_read", "Read"), markRead).build())
                .addAction(Notification.Action.Builder(null, SmsText.get(context, "comms_speak", "Speak"), speak).build())
                .build()
        )
    }

    internal fun dismiss(context: Context, address: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(smsNotificationKey(address), 0)
        dismissLegacy(manager, address)
    }

    private fun dismissLegacy(manager: NotificationManager, address: String) {
        val id = address.hashCode()
        val isLegacySms = runCatching {
            manager.activeNotifications.any { it.tag == null && it.id == id && it.notification.channelId == CHANNEL }
        }.getOrDefault(false)
        if (isLegacySms) manager.cancel(id)
    }

    fun sanitizeUrl(url: String): String {
        return runCatching {
            val uri = android.net.Uri.parse(url)
            val builder = uri.buildUpon().clearQuery()
            uri.queryParameterNames.forEach { name ->
                val lower = name.lowercase()
                if (lower != "utm_source" && lower != "utm_medium" && lower != "utm_campaign" &&
                    lower != "utm_term" && lower != "utm_content" && lower != "fbclid" &&
                    lower != "gclid" && lower != "msclkid" && lower != "mc_eid"
                ) {
                    builder.appendQueryParameter(name, uri.getQueryParameter(name))
                }
            }
            builder.build().toString()
        }.getOrDefault(url)
    }

    fun isSuspiciousSmishingText(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        val containsSuspiciousKeyword = lower.contains("verify") || lower.contains("bank") ||
            lower.contains("account suspended") || lower.contains("login") || lower.contains("urgent") || lower.contains("click")
        val containsIpOrUnsecureUrl = lower.contains("http://") ||
            Regex("""\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b""").containsMatchIn(text)
        return containsSuspiciousKeyword && containsIpOrUnsecureUrl
    }
}
