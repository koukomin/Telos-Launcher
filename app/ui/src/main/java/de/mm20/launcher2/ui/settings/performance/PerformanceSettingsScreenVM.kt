package de.mm20.launcher2.ui.settings.performance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.content.Context
import de.mm20.launcher2.ui.performance.DrawerBaseline
import de.mm20.launcher2.ui.performance.DrawerBaselineStore
import de.mm20.launcher2.ui.performance.ScrollFramePolicy
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class PerformanceSettingsScreenVM : ViewModel(), KoinComponent {
    private val settings: PerformanceSettings by inject()
    private val context: Context by inject()
    private val baselineMutex = Mutex()
    private val baselineStore by lazy {
        DrawerBaselineStore(context.applicationContext.getSharedPreferences("drawer_frame_baseline", Context.MODE_PRIVATE))
    }
    private val baselineState = MutableStateFlow<DrawerBaseline?>(null)
    internal val baseline = baselineState.asStateFlow()

    init {
        viewModelScope.launch {
            baselineMutex.withLock { baselineState.value = withContext(Dispatchers.IO) { baselineStore.read() } }
        }
    }

    internal fun saveBaseline(window: ScrollFramePolicy.Window) {
        viewModelScope.launch {
            baselineMutex.withLock {
                if (withContext(Dispatchers.IO) { baselineStore.save(window) }) {
                    baselineState.value = DrawerBaseline(window.frames, window.lateFrames, window.averageNanos)
                }
            }
        }
    }

    internal fun clearBaseline() {
        viewModelScope.launch {
            baselineMutex.withLock {
                if (withContext(Dispatchers.IO) { baselineStore.clear() }) baselineState.value = null
            }
        }
    }

    val automaticDeviceOptimization = settings.automaticDeviceOptimization
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val reduceAnimations = settings.reduceAnimations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val animationSpeed = settings.animationSpeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val searchDebounceMs = settings.searchDebounceMs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val iconCacheSize = settings.iconCacheSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Exposed as a 0-100 "bounciness" percentage (0 = no bounce, 100 = max bounce), converted
    // to/from the underlying Spring dampingRatio (1f = no bounce, 0.3f = max bounce we allow).
    val bouncePhysics = settings.bouncePhysics
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setReduceAnimations(reduce: Boolean) = settings.setReduceAnimations(reduce)
    fun setAutomaticDeviceOptimization(enabled: Boolean) = settings.setAutomaticDeviceOptimization(enabled)
    fun setAnimationSpeed(speed: Float) = settings.setAnimationSpeed(speed)
    fun setSearchDebounceMs(ms: Int) = settings.setSearchDebounceMs(ms)
    fun setIconCacheSize(size: Int) = settings.setIconCacheSize(size)

    fun setBouncePhysics(dampingRatio: Float) = settings.setBouncePhysics(dampingRatio)
}
