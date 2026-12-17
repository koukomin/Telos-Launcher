package de.mm20.launcher2.ktx

import android.accessibilityservice.AccessibilityService
import java.lang.ref.WeakReference

/**
 * Process-local registry of currently connected Telos [AccessibilityService] instances.
 *
 * Used by non-root call recording on Android 10+ so `AudioRecord` can be attributed to an active
 * AccessibilityService context, which AOSP's `AudioPolicyService` permits to concurrently capture
 * `VOICE_RECOGNITION` audio during active phone calls.
 */
object AccessibilityServiceRegistry {
    private val lock = Any()
    private val services = mutableListOf<WeakReference<AccessibilityService>>()

    fun register(service: AccessibilityService) {
        synchronized(lock) {
            pruneLocked()
            if (services.none { it.get() === service }) {
                services.add(WeakReference(service))
            }
        }
    }

    fun unregister(service: AccessibilityService) {
        synchronized(lock) {
            services.removeAll { ref ->
                val target = ref.get()
                target == null || target === service
            }
        }
    }

    fun activeService(): AccessibilityService? = synchronized(lock) {
        pruneLocked()
        services.firstOrNull()?.get()
    }

    fun isAnyActive(): Boolean = activeService() != null

    private fun pruneLocked() {
        services.removeAll { it.get() == null }
    }
}
