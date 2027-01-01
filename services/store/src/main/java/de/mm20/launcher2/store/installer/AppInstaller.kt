package de.mm20.launcher2.store.installer

import java.io.File

sealed interface InstallResult {
    data object Success : InstallResult
    /** The install was handed off to the system installer UI; the outcome isn't known yet. */
    data class Pending(val sessionId: Int? = null, val handoffId: String? = null, val freezeToken: String? = null) : InstallResult
    data class Failed(val reason: String, val cause: Throwable? = null, val signatureMismatch: Boolean = false) : InstallResult
}

/** An explicitly selectable installation path. External handlers always require user interaction. */
data class InstallerChoice(val id: String, val label: String)

/** Extra flags for split/bundle and privileged installs. */
data class InstallOptions(
    val allowDowngrade: Boolean = false,
    val replaceExisting: Boolean = true,
    val grantAllPermissions: Boolean = false,
    val allUsers: Boolean = false,
    val installerPackageName: String? = null,
)

interface AppInstaller {
    fun externalInstallers(): List<InstallerChoice> = emptyList()

    /**
     * True if at least one backend (Shizuku, root, or the standard session API, which is always
     * available) can install right now. In practice this is almost always true; it exists mainly
     * so callers can short-circuit before downloading an APK that couldn't be installed anyway.
     */
    suspend fun isAvailable(): Boolean

    /**
     * True only when the selected installer is currently authorized for silent installation.
     * External handlers and interactive Android sessions never qualify.
     */
    suspend fun canInstallSilently(): Boolean

    /** Noninteractive check: unlike the foreground probe, this must never request permission. */
    suspend fun canInstallSilentlyInBackground(): Boolean = false

    /** Installs [apk]. Suspends until the install finishes or is handed off to system UI. */
    suspend fun install(apk: File, packageName: String): InstallResult

    /** Background update: do not ask for permissions or fall back to interactive installation. */
    suspend fun installSilently(apk: File, packageName: String): InstallResult =
        InstallResult.Failed("Silent installation is not available")

    /** Preserve the selected install method across queueing and download. */
    suspend fun installAuthorized(apk: File, packageName: String, selectedInstaller: String, silentOnly: Boolean): InstallResult =
        InstallResult.Failed("Selected installer cannot honor this authorization")

    /** True when a previously handed-off system session is still present or cannot be checked safely. */
    fun hasPendingSystemInstall(packageName: String): Boolean = false

    /** Null/unknown is conservative; a retired exact session permits refreshing observed state,
     * not claiming success. Implementations must verify that the session is absent again. */
    suspend fun reconcileRetiredSession(packageName: String, pending: InstallResult.Pending): Boolean = false

    /** Installs a split-APK bundle ([apks] must include the base APK first). */
    suspend fun installSplits(
        apks: List<File>,
        packageName: String,
        installOptions: InstallOptions = InstallOptions(),
    ): InstallResult = when (apks.size) {
        0 -> InstallResult.Failed("No APK files selected")
        1 -> install(apks.first(), packageName)
        else -> InstallResult.Failed("Split APK installation is not supported by this installer")
    }
}
