package de.mm20.launcher2.appmanagement.tweaks

import android.content.Context
import android.util.Log
import de.mm20.launcher2.ktx.PrivilegedShell
import de.mm20.launcher2.preferences.tweaks.TweaksSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

object TweaksApplier : KoinComponent {
    private val settings: TweaksSettings by inject()

    suspend fun applySavedOnBoot(context: Context) = withContext(Dispatchers.IO) {
        val group = settings.data.first()
        if (!group.persistOnBoot) return@withContext
        if (!PrivilegedShell.available()) delay(8_000)
        if (!PrivilegedShell.available()) {
            Log.w("TweaksApplier", "no root/shizuku for boot tweaks")
            return@withContext
        }
        val snapshot = DeviceTweaks.probe(context, canReadPrivileged = true)
        for (tweak in snapshot.supported) {
            if (tweak.saved(group) && !DeviceTweaks.set(tweak, true)) {
                Log.w("TweaksApplier", "boot tweak failed: ${tweak.name}")
            }
        }
    }
}
