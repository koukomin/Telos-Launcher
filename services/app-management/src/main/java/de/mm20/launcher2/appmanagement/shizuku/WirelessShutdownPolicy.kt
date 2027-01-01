package de.mm20.launcher2.appmanagement.shizuku

import kotlinx.coroutines.CancellationException

/**
 * The optional post-start action must never write the USB or development master
 * settings, restart adbd, or restore any flags if Android/OEM changes them.
 *
 * AOSP AdbService has independent USB and Wi-Fi observers, and stops adbd if
 * both transports are disabled. After a *wireless launch*, UID 0 alone does not
 * establish that the server lives outside the adbd process/cgroup.
 */
internal object WirelessShutdownPolicy {
    // Recheck the transport settings inside the authorized shell, immediately
    // before the single write: acquiring a shell/connecting can take seconds.
    const val GUARDED_COMMAND =
        "if [ \"$(settings get global development_settings_enabled)\" = 1 ] && " +
            "[ \"$(settings get global adb_enabled)\" = 1 ] && " +
            "[ \"$(settings get global adb_wifi_enabled)\" = 1 ]; then " +
            "settings put global adb_wifi_enabled 0; else exit 77; fi"
    const val GUARD_REJECTED = 77

    data class Snapshot(
        val development: Int?,
        val usb: Int?,
        val wifi: Int?,
        val uid: Int?,
        val binder: Any?,
    ) {
        fun safeToDisable(): Boolean =
            development == 1 && usb == 1 && wifi == 1 &&
                (uid == 0 || uid == 2000) && binder != null

        fun sameServerAs(other: Snapshot): Boolean =
            binder != null && binder === other.binder && uid == other.uid
    }

    enum class Outcome {
        NotRequested, AlreadyOff, Unsafe, NotAttempted,
        VerifiedOff, Unverified, GlobalsChanged, BinderLost,
    }

    /**
     * Each writer returns true if a command might have been sent. A failed/
     * ambiguous privileged command must never be replayed via another backend.
     * Verification is independent of exit status or a Wi-Fi socket closing.
     */
    suspend fun run(
        requested: suspend () -> Boolean,
        read: () -> Snapshot,
        pause: suspend (Long) -> Unit,
        shizukuAvailable: () -> Boolean,
        viaShizuku: suspend () -> Boolean,
        viaPairedAdb: suspend (guard: suspend () -> Boolean) -> Boolean,
    ): Outcome {
        if (!requested()) return Outcome.NotRequested
        pause(800)
        if (!requested()) return Outcome.NotRequested
        val before = read()
        if (before.wifi == 0) return Outcome.AlreadyOff
        if (!before.safeToDisable()) return Outcome.Unsafe

        suspend fun stillSafe(): Boolean {
            if (!requested()) return false
            val current = read()
            return current.safeToDisable() && current.sameServerAs(before)
        }

        // The authorized Shizuku path is preferred, but it does not fall back
        // to root or another transport on a failed or ambiguous response.
        val attempted = try {
            if (shizukuAvailable()) {
                if (!stillSafe()) false else viaShizuku()
            } else {
                // The paired transport repeats the same guard just before dispatch.
                if (!stillSafe()) false else viaPairedAdb { stillSafe() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The transport response may be ambiguous. Verify only, never replay.
            true
        }
        if (!attempted) return Outcome.NotAttempted

        // Two consecutive positive observations, with bounded settling time.
        // Never "roll back" by re-enabling a debugging flag behind the user's back.
        var consecutiveOff = 0
        repeat(5) {
            pause(250)
            val after = read()
            if (!after.sameServerAs(before)) return Outcome.BinderLost
            if (after.development == 0 || after.usb == 0) return Outcome.GlobalsChanged
            if (after.development == before.development && after.usb == before.usb && after.wifi == 0) {
                consecutiveOff++
                if (consecutiveOff >= 2) return Outcome.VerifiedOff
            } else {
                consecutiveOff = 0
            }
        }
        return Outcome.Unverified
    }
}
