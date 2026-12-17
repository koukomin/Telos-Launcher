package de.mm20.launcher2.comms.sms

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsMessage
import org.json.JSONObject

/** Tracks callbacks in app-private storage so process recreation cannot turn a partial send into success. */
internal object SmsSendResults {
    private const val PREFS = "telos_sms_part_results"
    private const val SENT = "de.mm20.launcher2.sms.PART_SENT"
    private const val DELIVERED = "de.mm20.launcher2.sms.PART_DELIVERED"

    @Synchronized
    fun prepare(context: Context, row: Uri, count: Int): Pair<ArrayList<PendingIntent>, ArrayList<PendingIntent>> {
        val state = SmsPartResults.pending(count)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        prefs.all.forEach { (key, value) ->
            val created = (value as? String)?.let { runCatching { JSONObject(it).optLong("created", 0) }.getOrNull() } ?: 0
            if (created < cutoff) editor.remove(key)
        }
        val json = JSONObject().put("sent", state.sent).put("delivered", state.delivered).put("created", System.currentTimeMillis())
        check(editor.putString(row.toString(), json.toString()).commit())
        fun result(action: String, part: Int, mutable: Boolean): PendingIntent {
            val intent = Intent(context, SmsSentReceiver::class.java).apply {
                this.action = action
                data = Uri.Builder().scheme("telos-sms-result").authority("part")
                    .appendPath(row.authority).appendPath(row.lastPathSegment).appendPath(part.toString()).build()
                putExtra("row", row.toString())
                putExtra("part", part)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, part, intent, flags)
        }
        return ArrayList((0 until count).map { result(SENT, it, false) }) to
            ArrayList((0 until count).map { result(DELIVERED, it, true) })
    }

    @Synchronized
    fun handle(context: Context, intent: Intent, resultCode: Int): Boolean {
        if (intent.action != SENT && intent.action != DELIVERED) return false
        val row = intent.getStringExtra("row")?.let(Uri::parse) ?: return true
        if (row.scheme != "content" || row.authority !in setOf("sms", SentLog.AUTHORITY) || row.lastPathSegment?.toLongOrNull() == null) return true
        val index = intent.getIntExtra("part", -1)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = prefs.getString(row.toString(), null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return true
        val state = runCatching { SmsPartResults(json.getString("sent"), json.getString("delivered")) }.getOrNull() ?: return true
        val next = if (intent.action == SENT) state.sentPart(index, resultCode == Activity.RESULT_OK) else {
            val pdu = intent.getByteArrayExtra("pdu") ?: return true
            val format = intent.getStringExtra("format")
            @Suppress("DEPRECATION")
            val report = runCatching { if (format != null) SmsMessage.createFromPdu(pdu, format) else SmsMessage.createFromPdu(pdu) }.getOrNull() ?: return true
            when (deliveryReport(report.status, format, report.isStatusReportMessage)) {
                DeliveryReport.DELIVERED -> state.deliveredPart(index, true)
                DeliveryReport.FAILED -> state.deliveredPart(index, false)
                DeliveryReport.UNKNOWN -> return true
            }
        }
        if (next == state) return true
        json.put("sent", next.sent).put("delivered", next.delivered)
        if (!prefs.edit().putString(row.toString(), json.toString()).commit()) return true
        if (next.sendFailed) setType(context, row, Telephony.Sms.MESSAGE_TYPE_FAILED)
        else if (next.allSent) setType(context, row, Telephony.Sms.MESSAGE_TYPE_SENT)
        if (next.deliveryFailed) setStatus(context, row, Telephony.Sms.STATUS_FAILED)
        else if (next.allDelivered) setStatus(context, row, Telephony.Sms.STATUS_COMPLETE)
        return true
    }

    fun setType(context: Context, row: Uri, type: Int) {
        if (row.authority == SentLog.AUTHORITY) SentLog.update(context, row, type = type)
        else SmsStore.setType(context, row, type, keepFailed = type == Telephony.Sms.MESSAGE_TYPE_SENT)
    }

    private fun setStatus(context: Context, row: Uri, status: Int) {
        if (row.authority == SentLog.AUTHORITY) SentLog.update(context, row, status = status)
        else SmsStore.setStatus(context, row, status)
    }

}
