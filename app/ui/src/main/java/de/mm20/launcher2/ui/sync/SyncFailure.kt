package de.mm20.launcher2.ui.sync

import de.mm20.launcher2.i18n.R as I18nR
import java.io.FileNotFoundException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.crypto.AEADBadTagException

internal enum class SyncFailure(val message: Int) {
    PASSWORD(I18nR.string.tsync_error_password),
    ACCESS(I18nR.string.tsync_error_access),
    FOLDER(I18nR.string.tsync_error_folder),
    NETWORK(I18nR.string.tsync_error_network),
    INPUT(I18nR.string.tsync_error_input),
    HISTORY(I18nR.string.tsync_error_history),
    DELETE_LIMIT(I18nR.string.tsync_error_delete_limit),
    GENERIC(I18nR.string.tsync_error_generic),
}

// No command arguments, paths, credentials or untrusted provider messages reach the UI.
internal class SyncProblem(val reason: SyncFailure) : IllegalStateException()
internal fun syncFailure(error: Throwable): SyncFailure = when (error) {
    is SyncProblem -> error.reason
    is AEADBadTagException -> SyncFailure.PASSWORD
    is SecurityException -> SyncFailure.ACCESS
    is FileNotFoundException -> SyncFailure.FOLDER
    is UnknownHostException, is ConnectException, is SocketTimeoutException -> SyncFailure.NETWORK
    is IllegalArgumentException -> SyncFailure.INPUT
    else -> SyncFailure.GENERIC
}
internal fun syncStatusFailure(status: String?): SyncFailure =
    runCatching { SyncFailure.valueOf(status.orEmpty().substringAfter("⚠:")) }.getOrDefault(SyncFailure.GENERIC)
