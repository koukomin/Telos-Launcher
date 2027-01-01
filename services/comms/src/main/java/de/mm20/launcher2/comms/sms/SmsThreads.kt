package de.mm20.launcher2.comms.sms

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

data class SmsConversation(
    val threadId: Long,
    val address: String,
    val name: String?,
    val snippet: String,
    val date: Long,
    val unread: Int,
    val photoUri: String? = null,
)

data class SmsAttachment(val uri: String, val mimeType: String)

enum class SmsMessageStatus { UNKNOWN, SENDING, SENT, DELIVERED, DELIVERY_FAILED, FAILED }

data class SmsMessage(
    val id: String,
    val body: String,
    val date: Long,
    val outgoing: Boolean,
    val attachments: List<SmsAttachment> = emptyList(),
    val failed: Boolean = false,
    val status: SmsMessageStatus = SmsMessageStatus.UNKNOWN,
    /** The SIM (subscription) the message arrived on / was sent with, -1 when unknown. */
    val subId: Int = -1,
)

/**
 * Reads the text messages of the phone (the system keeps them, Telos is not the default SMS app)
 * and keeps a copy of what is sent from here, because the system does not store messages that
 * another app sends.
 */
object SmsThreads {

    /** One entry per conversation, newest first. Needs the READ_SMS permission. */
    fun conversations(context: Context): List<SmsConversation> {
        val fromThreads = conversationsFromThreads(context)
        return fromThreads.ifEmpty { conversationsFromMessages(context) }.let { withSentOnly(context, it) }
    }

    /** The conversation list of the system, which includes multimedia messages. */
    private fun conversationsFromThreads(context: Context): List<SmsConversation> = runCatching {
        val addresses = HashMap<Long, String>()
        context.contentResolver.query(Uri.parse("content://mms-sms/canonical-addresses"), null, null, null, null)?.use { c ->
            val id = c.getColumnIndex("_id")
            val address = c.getColumnIndex("address")
            if (id >= 0 && address >= 0) while (c.moveToNext()) {
                c.getString(address)?.takeIf { it.isNotBlank() }?.let { addresses[c.getLong(id)] = it }
            }
        }
        // The thread row only says whether anything is unread; count the unread messages
        // themselves so the badge shows the real number, for SMS and MMS alike.
        val unreadByThread = HashMap<Long, Int>()
        fun countUnread(uri: Uri, threadColumn: String, readColumn: String, typeColumn: String, inboxType: Int) {
            runCatching {
                context.contentResolver.query(
                    uri, arrayOf(threadColumn),
                    "$readColumn = 0 AND $typeColumn = ?", arrayOf(inboxType.toString()), null,
                )?.use { c -> while (c.moveToNext()) unreadByThread[c.getLong(0)] = (unreadByThread[c.getLong(0)] ?: 0) + 1 }
            }
        }
        countUnread(Telephony.Sms.CONTENT_URI, Telephony.Sms.THREAD_ID, Telephony.Sms.READ, Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
        countUnread(Telephony.Mms.CONTENT_URI, Telephony.Mms.THREAD_ID, Telephony.Mms.READ, Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
        val out = mutableListOf<SmsConversation>()
        val uri = Telephony.Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build()
        context.contentResolver.query(uri, null, null, null, "date DESC")?.use { c ->
            val id = c.getColumnIndex("_id")
            val date = c.getColumnIndex("date")
            val snippet = c.getColumnIndex("snippet")
            val read = c.getColumnIndex("read")
            val recipients = c.getColumnIndex("recipient_ids")
            val attachment = c.getColumnIndex("has_attachment")
            if (id < 0 || recipients < 0) return@runCatching emptyList()
            while (c.moveToNext()) {
                val numbers = c.getString(recipients).orEmpty().split(' ').mapNotNull { it.toLongOrNull() }.mapNotNull { addresses[it] }
                if (numbers.isEmpty()) continue
                val text = (if (snippet >= 0) c.getString(snippet).orEmpty() else "")
                    .ifBlank { if (attachment >= 0 && c.getInt(attachment) > 0) SmsText.get(context, "au_messages_attachment", "Attachment") else "" }
                val threadId = c.getLong(id)
                val unread = unreadByThread[threadId] ?: if (read >= 0 && c.getInt(read) == 0) 1 else 0
                out += SmsConversation(threadId, numbers.joinToString(", "), null, text,
                    if (date >= 0) c.getLong(date) else 0L, unread)
            }
        }
        out.map { it.withContact(context) }
    }.getOrDefault(emptyList())

    private fun conversationsFromMessages(context: Context): List<SmsConversation> = runCatching {
        val byThread = LinkedHashMap<Long, SmsConversation>()
        val unread = HashMap<Long, Int>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.READ, Telephony.Sms.TYPE),
            null, null, "${Telephony.Sms.DATE} DESC LIMIT 3000",
        )?.use { c ->
            while (c.moveToNext()) {
                val thread = c.getLong(0)
                if (c.getInt(4) == 0 && c.getInt(5) == Telephony.Sms.MESSAGE_TYPE_INBOX) unread[thread] = (unread[thread] ?: 0) + 1
                if (thread !in byThread) {
                    val address = c.getString(1).orEmpty()
                    byThread[thread] = SmsConversation(thread, address, null, c.getString(2).orEmpty(), c.getLong(3), 0)
                }
            }
        }
        byThread.values.map { it.copy(unread = unread[it.threadId] ?: 0).withContact(context) }
            .sortedByDescending { it.date }
    }.getOrDefault(emptyList())

    /** What was sent from Telos (before it was the default SMS app) to a number that has no conversation yet */
    private fun withSentOnly(context: Context, list: List<SmsConversation>): List<SmsConversation> {
        var nextId = -1L
        val result = list.toMutableList()
        SentLog.all(context).groupBy { it.first }.forEach { (address, sent) ->
            if (result.none { c -> c.address.split(", ").any { de.mm20.launcher2.comms.PhoneNumbers.match(it, address) } }) {
                val last = sent.maxByOrNull { it.second.date }!!.second
                result += SmsConversation(nextId, address, null, last.body, last.date, 0).withContact(context)
                nextId--
            }
        }
        return result.sortedByDescending { it.date }
    }

    /** The messages of one conversation, oldest first, with what was sent from Telos mixed in. */
    fun messages(context: Context, conversation: SmsConversation, smsLimit: Int = 500, mmsLimit: Int = 200): List<SmsMessage> = runCatching {
        val out = mutableListOf<SmsMessage>()
        val threadId = if (conversation.threadId >= 0) conversation.threadId else threadOf(context, conversation.address)
        if (threadId >= 0) {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.STATUS, Telephony.Sms.SUBSCRIPTION_ID),
                "${Telephony.Sms.THREAD_ID} = ?", arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} DESC, ${Telephony.Sms._ID} DESC LIMIT ${smsLimit.coerceAtLeast(1)}",
            )?.use { c ->
                while (c.moveToNext()) {
                    val type = c.getInt(3)
                    out += SmsMessage(
                        "s${c.getLong(0)}", c.getString(1).orEmpty(), c.getLong(2), type != Telephony.Sms.MESSAGE_TYPE_INBOX,
                        failed = type == Telephony.Sms.MESSAGE_TYPE_FAILED,
                        status = when (type) {
                            Telephony.Sms.MESSAGE_TYPE_OUTBOX, Telephony.Sms.MESSAGE_TYPE_QUEUED -> SmsMessageStatus.SENDING
                            Telephony.Sms.MESSAGE_TYPE_FAILED -> SmsMessageStatus.FAILED
                            Telephony.Sms.MESSAGE_TYPE_SENT -> when (if (c.isNull(4)) Telephony.Sms.STATUS_NONE else c.getInt(4)) {
                                Telephony.Sms.STATUS_COMPLETE -> SmsMessageStatus.DELIVERED
                                Telephony.Sms.STATUS_FAILED -> SmsMessageStatus.DELIVERY_FAILED
                                else -> SmsMessageStatus.SENT
                            }
                            else -> SmsMessageStatus.UNKNOWN
                        },
                        subId = if (c.isNull(5)) -1 else c.getInt(5),
                    )
                }
            }
        }
        if (threadId >= 0) out += mmsMessages(context, threadId, mmsLimit)
        SentLog.all(context)
            .filter { de.mm20.launcher2.comms.PhoneNumbers.match(it.first, conversation.address) }
            .forEach { out += it.second }
        // Same-millisecond messages keep a deterministic order across reloads instead of
        // jumping around: by date, then by the numeric part of the id.
        out.sortedWith(compareBy<SmsMessage> { it.date }.thenBy { it.id.drop(1).toLongOrNull() ?: 0L }.thenBy { it.id })
    }.getOrDefault(emptyList())

    /** Search the whole local conversation while keeping at most one message body in memory. */
    suspend fun matchesConversation(context: Context, conversation: SmsConversation, query: String): Boolean {
        val matcher = de.mm20.launcher2.comms.search.TelosSearch.StreamingMatcher(query)
        listOf(conversation.name, conversation.address, conversation.snippet).forEach(matcher::add)
        if (matcher.matches()) return true
        val threadId = if (conversation.threadId >= 0) conversation.threadId else threadOf(context, conversation.address)
        if (threadId >= 0) {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.BODY),
                "${Telephony.Sms.THREAD_ID} = ?", arrayOf(threadId.toString()), null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    matcher.add(cursor.getString(0))
                    if (matcher.matches()) return true
                }
            }
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI, arrayOf(Telephony.Mms._ID),
                "${Telephony.Mms.THREAD_ID} = ?", arrayOf(threadId.toString()), null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val message = StringBuilder()
                    context.contentResolver.query(
                        Uri.parse("content://mms/part"), arrayOf("ct", "text"), "mid = ?",
                        arrayOf(cursor.getLong(0).toString()), null,
                    )?.use { parts ->
                        while (parts.moveToNext()) if (parts.getString(0) == "text/plain") message.append(parts.getString(1).orEmpty())
                    }
                    matcher.add(message.toString())
                    if (matcher.matches()) return true
                }
            }
        }
        SentLog.all(context).filter { de.mm20.launcher2.comms.PhoneNumbers.match(it.first, conversation.address) }
            .forEach { matcher.add(it.second.body) }
        return matcher.matches()
    }

    /**
     * The thread of a number that has no conversation yet (a message was just written to it). Only the
     * default SMS app may create it; otherwise there is none and -1 is returned.
     */
    private fun threadOf(context: Context, address: String): Long = runCatching {
        val numbers = address.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (numbers.isEmpty() || !SmsRole.isDefault(context)) -1L
        else Telephony.Threads.getOrCreateThreadId(context, numbers)
    }.getOrDefault(-1L)

    private fun mmsMessages(context: Context, threadId: Long, limit: Int): List<SmsMessage> =
        // Some providers may not expose sub_id; MMS history must not vanish because of the SIM column.
        runCatching { mmsMessagesQuery(context, threadId, limit, withSubId = true) }
            .getOrElse { runCatching { mmsMessagesQuery(context, threadId, limit, withSubId = false) }.getOrDefault(emptyList()) }

    private fun mmsMessagesQuery(context: Context, threadId: Long, limit: Int, withSubId: Boolean): List<SmsMessage> {
        val out = mutableListOf<SmsMessage>()
        context.contentResolver.query(
            Telephony.Mms.CONTENT_URI,
            if (withSubId) arrayOf(Telephony.Mms._ID, Telephony.Mms.DATE, Telephony.Mms.MESSAGE_BOX, "sub_id")
            else arrayOf(Telephony.Mms._ID, Telephony.Mms.DATE, Telephony.Mms.MESSAGE_BOX),
            "${Telephony.Mms.THREAD_ID} = ?", arrayOf(threadId.toString()), "${Telephony.Mms.DATE} DESC, ${Telephony.Mms._ID} DESC LIMIT ${limit.coerceAtLeast(1)}",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val box = c.getInt(2)
                var text = ""
                val attachments = mutableListOf<SmsAttachment>()
                context.contentResolver.query(
                    Uri.parse("content://mms/part"), arrayOf("_id", "ct", "text"), "mid = ?", arrayOf(id.toString()), null,
                )?.use { p ->
                    while (p.moveToNext()) {
                        val type = p.getString(1).orEmpty()
                        when {
                            type == "text/plain" -> text += p.getString(2).orEmpty()
                            type.startsWith("image/") || type.startsWith("video/") || type.startsWith("audio/") ->
                                attachments += SmsAttachment("content://mms/part/${p.getLong(0)}", type)
                        }
                    }
                }
                out += SmsMessage(
                    "m$id", text, c.getLong(1) * 1000, box != Telephony.Mms.MESSAGE_BOX_INBOX, attachments,
                    failed = box == Telephony.Mms.MESSAGE_BOX_FAILED,
                    status = when (box) {
                        Telephony.Mms.MESSAGE_BOX_OUTBOX -> SmsMessageStatus.SENDING
                        Telephony.Mms.MESSAGE_BOX_SENT -> SmsMessageStatus.SENT
                        Telephony.Mms.MESSAGE_BOX_FAILED -> SmsMessageStatus.FAILED
                        else -> SmsMessageStatus.UNKNOWN
                    },
                    subId = if (!withSubId || c.isNull(3)) -1 else c.getInt(3),
                )
            }
        }
        return out
    }

    /** The name of the contact with [number], if any */
    fun displayNameOf(context: Context, number: String): String? = displayName(context, number)

    internal fun displayName(context: Context, number: String): String? =
        findContact(context, number)?.name

    private data class SmsContact(val name: String?, val photoUri: String?)

    private fun SmsConversation.withContact(context: Context): SmsConversation {
        if (',' in address) return this
        val contact = findContact(context, address) ?: return this
        return copy(name = contact.name, photoUri = contact.photoUri)
    }

    private fun findContact(context: Context, number: String): SmsContact? = runCatching {
        if (number.isBlank()) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)
        context.contentResolver.query(uri, projection, null, null, null)?.use {
            if (it.moveToFirst()) SmsContact(it.getString(0), it.getString(1)?.takeIf(String::isNotBlank)) else null
        }
    }.getOrNull()

    /**
     * Sends a message. As the default SMS app it goes into the system's message store, otherwise a
     * copy is kept by Telos (the system does not store what another app sends). Returns false when
     * it could not be sent.
     */
    fun send(context: Context, address: String, text: String, subId: Int = -1, wire: String? = null): Boolean {
        if (address.isBlank() || text.isBlank()) return false
        val stored = text.trim()
        val payload = (wire ?: stored).trim()
        val row = SmsStore.insertOutgoing(context, address, stored, subId)
            ?: SentLog.addPending(context, address, stored, subId)
            ?: return false
        val sent = SmsRepository(context).sendSms(address, payload, subId) { count ->
            SmsSendResults.prepare(context, row, count)
        }
        if (!sent) SmsSendResults.setType(context, row, Telephony.Sms.MESSAGE_TYPE_FAILED)
        return sent
    }

    /** Sends a multimedia message: [text] and the pictures or videos at [attachments]. Default SMS app only. */
    fun sendMms(context: Context, addresses: List<String>, text: String, attachments: List<Uri>, subId: Int = -1): Boolean {
        if (!SmsRole.isDefault(context) || addresses.isEmpty()) return false
        val parts = prepareMmsParts(text, attachments) { uri, index -> MmsMedia.read(context, uri, index) }
            ?: return false
        val row = MmsStore.insertOutgoing(context, addresses, parts, subId)
        val ok = MmsTransport.send(context, addresses, parts, row, subId)
        if (!ok) row?.let { MmsStore.setBox(context, it, Telephony.Mms.MESSAGE_BOX_FAILED) }
        return ok
    }
}

/** The messages sent from Telos, newest last, at most 500. Kept inside the app's private files. */
internal object SentLog {
    const val AUTHORITY = "telos-sms-local"
    private const val PREFS = "telos_sent_sms"
    private const val KEY = "items"
    private const val LAST_ID = "last_id"

    @Synchronized
    fun all(context: Context): List<Pair<String, SmsMessage>> = runCatching {
        val arr = JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]"))
        (0 until arr.length()).map { index ->
            val o = arr.getJSONObject(index)
            val id = o.optLong("id", o.getLong("d"))
            val type = o.optInt("type", Telephony.Sms.MESSAGE_TYPE_SENT)
            val delivery = o.optInt("status", Telephony.Sms.STATUS_NONE)
            val state = when (type) {
                Telephony.Sms.MESSAGE_TYPE_OUTBOX -> SmsMessageStatus.SENDING
                Telephony.Sms.MESSAGE_TYPE_FAILED -> SmsMessageStatus.FAILED
                Telephony.Sms.MESSAGE_TYPE_SENT -> when (delivery) {
                    Telephony.Sms.STATUS_COMPLETE -> SmsMessageStatus.DELIVERED
                    Telephony.Sms.STATUS_FAILED -> SmsMessageStatus.DELIVERY_FAILED
                    else -> SmsMessageStatus.SENT
                }
                else -> SmsMessageStatus.UNKNOWN
            }
            o.getString("a") to SmsMessage("t$id", o.getString("b"), o.getLong("d"), true,
                failed = type == Telephony.Sms.MESSAGE_TYPE_FAILED, status = state,
                subId = o.optInt("sub", -1))
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun addPending(context: Context, address: String, body: String, subId: Int = -1): Uri? = runCatching {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = JSONArray(prefs.getString(KEY, "[]"))
        var last = prefs.getLong(LAST_ID, 0)
        for (index in 0 until old.length()) {
            val item = old.getJSONObject(index)
            last = maxOf(last, item.optLong("id", item.getLong("d")))
        }
        val id = maxOf(System.currentTimeMillis(), Math.addExact(last, 1L))
        val next = JSONArray()
        for (index in maxOf(0, old.length() - 499) until old.length()) next.put(old.getJSONObject(index))
        next.put(JSONObject().put("id", id).put("a", address).put("b", body)
            .put("d", System.currentTimeMillis()).put("type", Telephony.Sms.MESSAGE_TYPE_OUTBOX)
            .put("status", Telephony.Sms.STATUS_PENDING).put("sub", subId))
        check(prefs.edit().putString(KEY, next.toString()).putLong(LAST_ID, id).commit())
        LocalMessageChanges.changed()
        Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(id.toString()).build()
    }.getOrNull()

    @Synchronized
    fun deleteId(context: Context, id: String): Int {
        val target = id.toLongOrNull() ?: return 0
        var removed = false
        return remove(context) { item ->
            val match = !removed && item.optLong("id", item.getLong("d")) == target
            if (match) removed = true
            match
        }
    }

    @Synchronized
    fun deleteAddress(context: Context, address: String): Int =
        remove(context) { item -> de.mm20.launcher2.comms.PhoneNumbers.match(item.getString("a"), address) }

    private fun remove(context: Context, matches: (JSONObject) -> Boolean): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = JSONArray(prefs.getString(KEY, "[]"))
        val kept = JSONArray()
        var removed = 0
        for (index in 0 until old.length()) {
            val item = old.getJSONObject(index)
            if (matches(item)) removed++ else kept.put(item)
        }
        if (removed > 0) {
            check(prefs.edit().putString(KEY, kept.toString()).commit())
            LocalMessageChanges.changed()
        }
        return removed
    }

    @Synchronized
    fun update(context: Context, row: Uri, type: Int? = null, status: Int? = null) {
        val id = row.lastPathSegment?.toLongOrNull() ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY, "[]")) }.getOrNull() ?: return
        for (index in 0 until arr.length()) {
            val item = arr.getJSONObject(index)
            if (item.optLong("id", item.getLong("d")) != id) continue
            if (type != null && !(type == Telephony.Sms.MESSAGE_TYPE_SENT &&
                    item.optInt("type") == Telephony.Sms.MESSAGE_TYPE_FAILED)) item.put("type", type)
            if (status != null) item.put("status", status)
            if (prefs.edit().putString(KEY, arr.toString()).commit()) LocalMessageChanges.changed()
            return
        }
    }
}
