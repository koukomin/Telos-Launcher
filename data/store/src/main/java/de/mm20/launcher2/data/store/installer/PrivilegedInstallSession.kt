package de.mm20.launcher2.data.store.installer

import java.io.File

internal data class InstallCommandResult(val exitCode: Int, val output: String)

internal fun parseInstallSessionId(output: String): String? =
    Regex("""\[(\d+)]""").find(output)?.groupValues?.get(1)
        ?: Regex("""(?i)session(?:\s+id)?[:\s]+(\d+)""").find(output)?.groupValues?.get(1)

internal fun installCommandSucceeded(exitCode: Int, output: String): Boolean =
    exitCode == 0 && (
        output.isBlank() ||
            output.lineSequence().any { line ->
                val text = line.trim()
                text.equals("Success", true) || text.startsWith("Success", true)
            }
        )

/** Explicit sessions keep command failures separate from APK streaming and final commit. */
internal suspend fun installPrivilegedSession(
    apk: File,
    userId: Int,
    preserveEnabled: Boolean = false,
    allowDowngrade: Boolean = false,
    replaceExisting: Boolean = true,
    installerPackageName: String? = null,
    run: suspend (List<String>, File?) -> InstallCommandResult,
): BackendInstallResult = installPrivilegedSession(
    apks = listOf(apk),
    userId = userId,
    preserveEnabled = preserveEnabled,
    allowDowngrade = allowDowngrade,
    replaceExisting = replaceExisting,
    grantAllPermissions = false,
    allUsers = false,
    installerPackageName = installerPackageName,
    run = run,
)

private val SAFE_INSTALLER_PKG_REGEX = Regex("^[a-zA-Z0-9._]+$")

/** Multi-APK privileged install session (`pm install-create` -> `install-write` x N -> `install-commit`). */
internal suspend fun installPrivilegedSession(
    apks: List<File>,
    userId: Int,
    preserveEnabled: Boolean = false,
    allowDowngrade: Boolean = false,
    replaceExisting: Boolean = true,
    grantAllPermissions: Boolean = false,
    allUsers: Boolean = false,
    installerPackageName: String? = null,
    run: suspend (List<String>, File?) -> InstallCommandResult,
): BackendInstallResult {
    require(userId >= 0 && apks.isNotEmpty() && apks.all { it.length() > 0 })
    val totalSize = apks.sumOf { it.length() }
    val args = mutableListOf(
        "pm", "install-create",
        if (replaceExisting) "-r" else "-R",
        "--user", if (allUsers) "all" else userId.toString(),
        "-S", totalSize.toString(),
    )
    if (allowDowngrade) args.add("-d")
    if (grantAllPermissions) args.add("-g")
    if (installerPackageName != null) {
        if (!SAFE_INSTALLER_PKG_REGEX.matches(installerPackageName)) {
            return BackendInstallResult.Failed("Invalid installer package name")
        }
        args.add("-i")
        args.add(installerPackageName)
    }
    var created = run(args + if (preserveEnabled) listOf("--skip-enable") else emptyList(), null)
    if (created.exitCode != 0 && preserveEnabled) created = run(args, null)
    val session = parseInstallSessionId(created.output).takeIf { created.exitCode == 0 }
    var sessionError: String? = created.output
    if (session != null) {
        var committed = false
        try {
            var allWritten = true
            apks.forEachIndexed { index, apkFile ->
                val splitName = if (index == 0) "base.apk" else "split_${index}.apk"
                val written = run(
                    listOf("pm", "install-write", "-S", apkFile.length().toString(), session, splitName, "-"),
                    apkFile,
                )
                if (!installCommandSucceeded(written.exitCode, written.output)) {
                    sessionError = "install-write ($splitName): ${written.output}"
                    allWritten = false
                    return@forEachIndexed
                }
            }
            if (allWritten) {
                val result = run(listOf("pm", "install-commit", session), null)
                committed = installCommandSucceeded(result.exitCode, result.output)
                if (committed) return BackendInstallResult.Success
                sessionError = "install-commit: ${result.output}"
            }
        } finally {
            if (!committed) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { run(listOf("pm", "install-abandon", session), null) }
            }
        }
    } else {
        sessionError = "install-create: ${created.output}"
    }
    if (apks.size == 1 && !grantAllPermissions && !allUsers && installerPackageName.isNullOrBlank()) {
        val streamed = stdinInstall(apks.first(), userId, preserveEnabled, allowDowngrade, replaceExisting, run)
        if (streamed is BackendInstallResult.Success) return streamed
    }
    return BackendInstallResult.Failed(sessionError ?: "install failed")
}

private suspend fun stdinInstall(
    apk: File,
    userId: Int,
    preserveEnabled: Boolean,
    allowDowngrade: Boolean,
    replaceExisting: Boolean,
    run: suspend (List<String>, File?) -> InstallCommandResult,
): BackendInstallResult {
    var args = apkInstallArguments(apk.length(), userId, preserveEnabled, allowDowngrade, replaceExisting)
    var result = run(args, apk)
    if (!installCommandSucceeded(result.exitCode, result.output) && preserveEnabled &&
        unsupportedPreserveFlag(result.output)
    ) {
        args = apkInstallArguments(apk.length(), userId, false, allowDowngrade, replaceExisting)
        result = run(args, apk)
    }
    return if (installCommandSucceeded(result.exitCode, result.output)) BackendInstallResult.Success
    else BackendInstallResult.Failed("install: ${result.output}")
}
