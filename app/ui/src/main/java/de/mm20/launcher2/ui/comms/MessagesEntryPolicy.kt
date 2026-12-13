package de.mm20.launcher2.ui.comms

/** The standalone Messages entry is independent of the Phone app's optional SMS tab. */
internal fun isMessagesTabAvailable(
    messagesEntry: Boolean,
    messagesEnabled: Boolean,
    userSetPhoneTab: Boolean,
    showPhoneTab: Boolean,
    defaultSms: Boolean,
): Boolean = messagesEntry || (messagesEnabled && if (userSetPhoneTab) showPhoneTab else defaultSms)
