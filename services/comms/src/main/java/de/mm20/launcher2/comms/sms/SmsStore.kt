package de.mm20.launcher2.comms.sms

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony

/**
 * Writes to the system's message store. Only the default SMS app may do that, so every function
 * does nothing (and says so) when Telos is not the default.
 */
object SmsStore {

    fun insertInbox(context: Context, address: String, body: String, date: Long): Uri? {
        if (!SmsRole.isDefault(context)) return null
        return runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.DATE_SENT, date)
                put(Telephony.Sms.READ, 0)
                put(Telephony.Sms.SEEN, 0)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            }
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        }.getOrNull()
    }

    /** A message that is about to be sent, in the outbox until the result is known */
    fun insertOutgoing(context: Context, address: String, body: String, subId: Int = -1): Uri? {
        if (!SmsRole.isDefault(context)) return null
        return runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            context.contentResolver.insert(Telephony.Sms.Outbox.CONTENT_URI, values)
        }.getOrNull()
    }

    /** [keepFailed]: a message of several parts reports once per part; one failed part keeps the whole message failed */
    fun setType(context: Context, uri: Uri, type: Int, keepFailed: Boolean = false) {
        runCatching {
            val values = ContentValues().apply { put(Telephony.Sms.TYPE, type) }
            if (keepFailed) {
                context.contentResolver.update(uri, values, "${Telephony.Sms.TYPE} != ?", arrayOf(Telephony.Sms.MESSAGE_TYPE_FAILED.toString()))
            } else {
                context.contentResolver.update(uri, values, null, null)
            }
        }
    }

    fun setStatus(context: Context, uri: Uri, status: Int) {
        runCatching {
            context.contentResolver.update(uri, ContentValues().apply { put(Telephony.Sms.STATUS, status) }, null, null)
        }
    }

    /** What the user opened is read now */
    fun markThreadRead(context: Context, threadId: Long) {
        if (threadId < 0 || !SmsRole.isDefault(context)) return
        val values = ContentValues().apply { put(Telephony.Sms.READ, 1); put(Telephony.Sms.SEEN, 1) }
        runCatching {
            context.contentResolver.update(Telephony.Sms.CONTENT_URI, values, "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0", arrayOf(threadId.toString()))
        }
        runCatching {
            context.contentResolver.update(Telephony.Mms.CONTENT_URI, values, "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0", arrayOf(threadId.toString()))
        }
    }

    fun markThreadUnread(context: Context, threadId: Long) {
        if (threadId < 0 || !SmsRole.isDefault(context)) return
        val values = ContentValues().apply { put(Telephony.Sms.READ, 0) }
        runCatching {
            context.contentResolver.update(Telephony.Sms.CONTENT_URI, values, "${Telephony.Sms.THREAD_ID} = ?", arrayOf(threadId.toString()))
        }
    }

    fun deleteThread(context: Context, threadId: Long, address: String): Boolean {
        if (address.isBlank() || !SmsRole.isDefault(context)) return false
        val id = threadId.toString()
        return deleteConversationStores(
            deleteSms = { if (threadId < 0) 0 else context.contentResolver.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms.THREAD_ID} = ?", arrayOf(id)) },
            deleteMms = { if (threadId < 0) 0 else context.contentResolver.delete(Telephony.Mms.CONTENT_URI, "${Telephony.Mms.THREAD_ID} = ?", arrayOf(id)) },
            deletePrivate = { SentLog.deleteAddress(context, address) },
        )
    }

    fun deleteMessage(context: Context, messageId: String): Boolean {
        if (!SmsRole.isDefault(context)) return false
        return deleteSelectedMessage(messageId,
            deleteSms = { id -> context.contentResolver.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms._ID} = ?", arrayOf(id)) },
            deleteMms = { id -> context.contentResolver.delete(Telephony.Mms.CONTENT_URI, "${Telephony.Mms._ID} = ?", arrayOf(id)) },
            deletePrivate = { id -> SentLog.deleteId(context, id) },
        )
    }

    fun deleteOlderThan(context: Context, olderThanMs: Long) {
        if (!SmsRole.isDefault(context) || olderThanMs <= 0) return
        val cut = olderThanMs.toString()
        runCatching { context.contentResolver.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms.DATE} < ?", arrayOf(cut)) }
        runCatching { context.contentResolver.delete(Telephony.Mms.CONTENT_URI, "${Telephony.Mms.DATE} < ?", arrayOf((olderThanMs / 1000).toString())) }
    }
}
