package de.mm20.launcher2.comms.sms

/** INVARIANT: A multipart message is sent only after every part succeeds. */
internal data class SmsPartResults(
    val sent: String,
    val delivered: String,
) {
    init { require(sent.isNotEmpty() && sent.length == delivered.length) }

    fun sentPart(index: Int, success: Boolean): SmsPartResults {
        if (index !in sent.indices || sent[index] == 'f' || (success && sent[index] != '?')) return this
        return copy(sent = sent.replaceRange(index, index + 1, if (success) "s" else "f"))
    }

    fun deliveredPart(index: Int, success: Boolean): SmsPartResults {
        if (index !in delivered.indices || delivered[index] == 'f' || (success && delivered[index] != '?')) return this
        return copy(delivered = delivered.replaceRange(index, index + 1, if (success) "s" else "f"))
    }

    val sendFailed: Boolean get() = 'f' in sent
    val allSent: Boolean get() = sent.all { it == 's' }
    val deliveryFailed: Boolean get() = 'f' in delivered
    val allDelivered: Boolean get() = delivered.all { it == 's' }

    companion object {
        fun pending(count: Int): SmsPartResults {
            require(count in 1..10_000)
            return SmsPartResults("?".repeat(count), "?".repeat(count))
        }
    }
}

internal enum class DeliveryReport { DELIVERED, FAILED, UNKNOWN }

/** Do not interpret an ambiguous zero status as GSM delivery without knowing the report format. */
internal fun deliveryReport(status: Int, format: String?, isStatusReport: Boolean): DeliveryReport = when {
    !isStatusReport -> DeliveryReport.UNKNOWN
    status == (2 shl 16) && format != "3gpp" -> DeliveryReport.DELIVERED
    status == 0 && format == "3gpp" -> DeliveryReport.DELIVERED
    status in 64..255 && format == "3gpp" -> DeliveryReport.FAILED
    else -> DeliveryReport.UNKNOWN
}
