package de.mm20.launcher2.preferences.ui

import de.mm20.launcher2.preferences.LauncherDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class PerformanceSettings internal constructor(
    private val dataStore: LauncherDataStore,
) {
    val automaticDeviceOptimization
        get() = dataStore.data.map { it.performance.automaticDeviceOptimization }.distinctUntilChanged()

    fun setAutomaticDeviceOptimization(enabled: Boolean) {
        dataStore.update { it.copy(performance = it.performance.copy(automaticDeviceOptimization = enabled)) }
    }

    val reduceAnimations
        get() = dataStore.data.map { it.performance.performanceReduceAnimations }.distinctUntilChanged()

    fun setReduceAnimations(reduce: Boolean) {
        dataStore.update { it.copy(performance = it.performance.copy(performanceReduceAnimations = reduce)) }
    }

    val animationSpeed
        get() = dataStore.data.map { it.performance.performanceAnimationSpeed }.distinctUntilChanged()

    fun setAnimationSpeed(speed: Float) {
        dataStore.update { it.copy(performance = it.performance.copy(performanceAnimationSpeed = speed)) }
    }

    /** Spring dampingRatio for gesture release/back animations. 1f = no bounce (default),
     * lower values overshoot before settling. */
    val bouncePhysics
        get() = dataStore.data.map { it.performance.performanceBouncePhysics }.distinctUntilChanged()

    fun setBouncePhysics(dampingRatio: Float) {
        dataStore.update { it.copy(performance = it.performance.copy(performanceBouncePhysics = dampingRatio)) }
    }

    val searchDebounceMs
        get() = dataStore.data.map { it.performance.performanceSearchDebounceMs }.distinctUntilChanged()

    fun setSearchDebounceMs(ms: Int) {
        dataStore.update { it.copy(performance = it.performance.copy(performanceSearchDebounceMs = ms)) }
    }

    val iconCacheSize
        get() = dataStore.data.map { it.performance.performanceIconCacheSize }.distinctUntilChanged()

    fun setIconCacheSize(size: Int) {
        dataStore.update { it.copy(performance = it.performance.copy(performanceIconCacheSize = size)) }
    }
}
