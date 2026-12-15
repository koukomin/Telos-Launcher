package de.mm20.launcher2.data.comms

import android.provider.ContactsContract.CommonDataKinds

/** Account-specific links, high-resolution photos and custom app rows cannot be moved losslessly. */
private val portableContactTypes = setOf(
    CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
    CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
    CommonDataKinds.Email.CONTENT_ITEM_TYPE,
    CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
    CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
    CommonDataKinds.Note.CONTENT_ITEM_TYPE,
    CommonDataKinds.Nickname.CONTENT_ITEM_TYPE,
    CommonDataKinds.Website.CONTENT_ITEM_TYPE,
    CommonDataKinds.Event.CONTENT_ITEM_TYPE,
    CommonDataKinds.Im.CONTENT_ITEM_TYPE,
    CommonDataKinds.SipAddress.CONTENT_ITEM_TYPE,
    CommonDataKinds.Relation.CONTENT_ITEM_TYPE,
)

internal fun canMoveContactData(rawCount: Int, readOnly: Boolean, dataSet: String?, rowTypes: List<String>, anyReadOnlyRow: Boolean, userProfile: Boolean = false): Boolean =
    rawCount == 1 && !readOnly && !userProfile && dataSet == null && rowTypes.isNotEmpty() &&
        !anyReadOnlyRow && rowTypes.all { it in portableContactTypes }

/** Account targets must still exist and have a contacts sync adapter that accepts changes. */
internal fun canMoveToContactAccount(name: String?, type: String?, accountExists: Boolean, canUpload: Boolean): Boolean =
    if (name == null && type == null) true else name != null && type != null && accountExists && canUpload
