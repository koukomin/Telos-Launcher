package de.mm20.launcher2.data.comms

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import java.util.Base64

/** Inserts one complete card atomically using Android's device-local account convention. */
internal fun importContactCard(resolver: ContentResolver, fields: List<ContactVCard.Field>): Boolean {
    if (!fitsContactBatch(fields)) return false
    val ops = arrayListOf(
        ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .build(),
    )

    fun add(mime: String, vararg values: Pair<String, Any?>) {
        val operation = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, mime)
        for ((column, value) in values) {
            if (value != null && value != "") operation.withValue(column, value)
        }
        ops += operation.build()
    }
    fun first(kind: String) = fields.firstOrNull { it.kind == kind }
    fun ContactVCard.Field.tag(home: Int, work: Int, other: Int) = when {
        "HOME" in types -> home
        "WORK" in types -> work
        else -> other
    }

    val n = first("N")?.parts().orEmpty()
    val name = first("FN")?.text()?.trim()?.takeIf(String::isNotEmpty)
    if (name != null || n.any(String::isNotBlank)) {
        add(
            StructuredName.CONTENT_ITEM_TYPE,
            StructuredName.DISPLAY_NAME to name,
            StructuredName.FAMILY_NAME to n.getOrNull(0), StructuredName.GIVEN_NAME to n.getOrNull(1),
            StructuredName.MIDDLE_NAME to n.getOrNull(2), StructuredName.PREFIX to n.getOrNull(3),
            StructuredName.SUFFIX to n.getOrNull(4),
        )
    }
    val org = first("ORG")?.parts().orEmpty()
    val title = first("TITLE")?.text()
    if (org.any(String::isNotBlank) || !title.isNullOrBlank()) {
        add(
            Organization.CONTENT_ITEM_TYPE,
            Organization.COMPANY to org.firstOrNull(), Organization.TITLE to title,
            Organization.DEPARTMENT to org.drop(1).filter(String::isNotBlank).joinToString(" / "),
        )
    }
    for (field in fields.distinct()) {
        if (field.kind == "PHOTO") continue
        val value = field.text().trim()
        if (value.isEmpty()) continue
        when (field.kind) {
            "TEL" -> {
                val number = value.removePrefix("tel:").trim()
                if (number.isNotEmpty()) add(
                    Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to number,
                    Phone.TYPE to when {
                        "FAX" in field.types && "WORK" in field.types -> Phone.TYPE_FAX_WORK
                        "FAX" in field.types && "HOME" in field.types -> Phone.TYPE_FAX_HOME
                        "CELL" in field.types || "MOBILE" in field.types -> Phone.TYPE_MOBILE
                        else -> field.tag(Phone.TYPE_HOME, Phone.TYPE_WORK, Phone.TYPE_OTHER)
                    },
                )
            }
            "EMAIL" -> {
                val email = value.removePrefix("mailto:").trim()
                if (email.isNotEmpty()) add(
                    Email.CONTENT_ITEM_TYPE, Email.ADDRESS to email,
                    Email.TYPE to field.tag(Email.TYPE_HOME, Email.TYPE_WORK, Email.TYPE_OTHER),
                )
            }
            "ADR" -> {
                val p = field.parts()
                if (p.all(String::isBlank)) continue
                add(
                    StructuredPostal.CONTENT_ITEM_TYPE,
                    StructuredPostal.TYPE to field.tag(StructuredPostal.TYPE_HOME, StructuredPostal.TYPE_WORK, StructuredPostal.TYPE_OTHER),
                    StructuredPostal.POBOX to p.getOrNull(0), StructuredPostal.NEIGHBORHOOD to p.getOrNull(1),
                    StructuredPostal.STREET to p.getOrNull(2), StructuredPostal.CITY to p.getOrNull(3),
                    StructuredPostal.REGION to p.getOrNull(4), StructuredPostal.POSTCODE to p.getOrNull(5),
                    StructuredPostal.COUNTRY to p.getOrNull(6),
                )
            }
            "NOTE" -> add(Note.CONTENT_ITEM_TYPE, Note.NOTE to value)
            "URL" -> add(Website.CONTENT_ITEM_TYPE, Website.URL to value)
            "BDAY", "ANNIVERSARY" -> if (datePattern.matches(value)) add(
                Event.CONTENT_ITEM_TYPE, Event.START_DATE to normalizeDate(value),
                Event.TYPE to if (field.kind == "BDAY") Event.TYPE_BIRTHDAY else Event.TYPE_ANNIVERSARY,
            )
            "NICKNAME" -> add(Nickname.CONTENT_ITEM_TYPE, Nickname.NAME to value)
        }
    }
    if (ops.size == 1) return false
    fields.firstNotNullOfOrNull(::decodePhoto)?.let { add(Photo.CONTENT_ITEM_TYPE, Photo.PHOTO to it) }
    return runCatching { resolver.applyBatch(ContactsContract.AUTHORITY, ops); true }.getOrDefault(false)
}

private val datePattern = Regex("(?:[0-9]{4}-?[0-9]{2}-?[0-9]{2}|--[0-9]{2}-?[0-9]{2})")
private fun normalizeDate(value: String): String {
    val digits = value.replace("-", "")
    return if (digits.length == 4) "--${digits.take(2)}-${digits.takeLast(2)}"
    else "${digits.take(4)}-${digits.substring(4, 6)}-${digits.takeLast(2)}"
}

internal fun isRecoverableCard(fields: List<ContactVCard.Field>): Boolean =
    fitsContactBatch(fields) && fields.any { field ->
        when (field.kind) {
            "FN" -> field.text().isNotBlank()
            "N" -> field.parts().any(String::isNotBlank)
            "TEL" -> field.text().trim().removePrefix("tel:").isNotBlank()
            "EMAIL" -> field.text().trim().removePrefix("mailto:").isNotBlank()
            else -> false
        }
    }

private fun fitsContactBatch(fields: List<ContactVCard.Field>): Boolean =
    fields.sumOf { if (it.kind == "PHOTO") 0 else it.value.length } <= 96 * 1024

// See the Android Contacts batch transaction size: one vCard gets at most one bounded inline image.
private fun decodePhoto(field: ContactVCard.Field): ByteArray? {
    if (!field.inlinePhoto || field.value.length > 350_000) return null
    val raw = if (field.value.startsWith("data:", true)) {
        if (!field.value.substringBefore(',').endsWith(";base64", true)) return null
        field.value.substringAfter(',', "")
    } else field.value
    val bytes = runCatching { Base64.getDecoder().decode(raw.filterNot(Char::isWhitespace)) }.getOrNull() ?: return null
    if (bytes.isEmpty() || bytes.size > 256 * 1024) return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    return runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        bytes.takeIf { opts.outMimeType in setOf("image/jpeg", "image/png", "image/webp") &&
            opts.outWidth in 1..2048 && opts.outHeight in 1..2048 }
    }.getOrNull()
}
