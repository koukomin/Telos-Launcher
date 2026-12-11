package de.mm20.launcher2.ui.common.microg

import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Let the device's registered Google authenticator handle account creation. */
object MicroGCheckHelper {
    private const val GOOGLE_ACCOUNT_TYPE = "com.google"

    fun addGoogleAccount(context: Context): Boolean {
        val manager = AccountManager.get(context)
        if (manager.authenticatorTypes.none { it.type == GOOGLE_ACCOUNT_TYPE }) return false

        val addAccount = Intent(Settings.ACTION_ADD_ACCOUNT)
            .putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf(GOOGLE_ACCOUNT_TYPE))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(addAccount)
            true
        } catch (_: android.content.ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
