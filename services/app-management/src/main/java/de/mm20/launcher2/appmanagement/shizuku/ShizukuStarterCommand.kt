package de.mm20.launcher2.appmanagement.shizuku

internal const val SHIZUKU_STARTER_LAUNCHED = "TELOS_SHIZUKU_STARTER_LAUNCHED"

internal fun quoteStarterArgument(argument: String): String =
    "'" + argument.replace("'", "'\\''") + "'"

internal fun shizukuStarterLaunch(starter: String, apk: String, preserveExisting: Boolean): String =
    "${quoteStarterArgument(starter)} --apk=${quoteStarterArgument(apk)}" +
        if (preserveExisting) " --keep-existing" else ""

internal fun prepareShizukuStarter(source: String, destination: String): String {
    val input = quoteStarterArgument(source)
    val output = quoteStarterArgument(destination)
    return "(cp $input $output 2>/dev/null || cat $input > $output) && chmod 755 $output"
}

internal fun detachedShizukuStarter(prepare: String, launch: String): String =
    """
    if ! { $prepare; }; then
        printf '%s\n' 'Cannot copy or chmod the Shizuku starter'
        exit 1
    fi
    if ! command -v nohup >/dev/null 2>&1; then
        printf '%s\n' 'Wireless ADB shell does not provide nohup'
        exit 1
    fi
    nohup $launch </dev/null >/dev/null 2>&1 &
    printf '%s\n' '$SHIZUKU_STARTER_LAUNCHED'
    """.trimIndent()
