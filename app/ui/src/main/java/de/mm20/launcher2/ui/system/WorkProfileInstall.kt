package de.mm20.launcher2.ui.system

import android.content.Context
import android.os.Process
import de.mm20.launcher2.ktx.TelosShellEngine
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.profiles.ProfileManager

// INVARIANT: a user-selected existing package is installed only for the selected work profile.
internal fun workProfileInstallExistingArgs(packageName: String, userId: Int): Array<String> {
    require(userId >= 0 && TelosShellEngine.isValidPackageName(packageName))
    return arrayOf("pm", "install-existing", "--user", userId.toString(), packageName)
}

internal suspend fun installExistingInWorkProfile(context: Context, manager: ProfileManager, target: Profile, packageName: String): Boolean {
    if (target.type != Profile.Type.Work || target.userHandle == Process.myUserHandle() ||
        manager.getProfileStateOnce(target)?.locked != false
    ) return false
    val args = runCatching { workProfileInstallExistingArgs(packageName, target.userHandle.hashCode()) }.getOrNull() ?: return false
    TelosShellEngine.init(context)
    val result = TelosShellEngine.execArgsResult(args, retryAfterFailure = false)
    return result.isSuccess && result.stdout.contains("installed", ignoreCase = true)
}
