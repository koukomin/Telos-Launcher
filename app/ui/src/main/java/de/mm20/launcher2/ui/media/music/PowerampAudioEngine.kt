package de.mm20.launcher2.ui.media.music

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioOutputRoute(val key: String, val label: String) {
    SPEAKER("speaker", "Speaker"),
    WIRED("wired", "Wired"),
    BLUETOOTH("bluetooth", "Bluetooth"),
    USB_DAC("usb_dac", "USB DAC"),
}

enum class ParametricFilterType { PEAK, LOW_SHELF, HIGH_SHELF }

data class ParametricBand(
    val frequencyHz: Float,
    val gainDb: Float,
    val qFactor: Float = 1.41f,
    val type: ParametricFilterType = ParametricFilterType.PEAK,
)

data class PowerampEqPreset(
    val name: String,
    val preampDb: Float,
    val bandsDb: List<Float>, // 10-band: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz
)

data class PowerampState(
    val eqEnabled: Boolean = true,
    val parametricMode: Boolean = false,
    val activePresetName: String = "Flat",
    val preampDb: Float = 0f,
    val bandsDb: List<Float> = List(10) { 0f },
    val bassKnob: Float = 0f,       // 0..100
    val trebleKnob: Float = 0f,     // 0..100
    val stereoExpand: Float = 0f,   // 0..100
    val balance: Float = 0f,        // -1.0 (L) .. +1.0 (R)
    val limiterEnabled: Boolean = true,
    val compressorEnabled: Boolean = false,
    val gaplessPlayback: Boolean = true,
    val crossfadeSeconds: Float = 0f,
    val replayGainMode: String = "Track",
    val tempo: Float = 1.0f,
    val systemWideEqEnabled: Boolean = true,
)

/**
 * Poweramp & Poweramp Equalizer audio engine state, presets, AutoEQ parser,
 * and per-output-device preset routing for Telos Media -> Music.
 */
object PowerampAudioEngine {
    private const val PREFS = "telos_poweramp_audio"
    private const val KEY_EQ_ENABLED = "eq_enabled"
    private const val KEY_PRESET = "active_preset"
    private const val KEY_PREAMP = "preamp_db"
    private const val KEY_BASS = "bass_knob"
    private const val KEY_TREBLE = "treble_knob"
    private const val KEY_LIMITER = "limiter_enabled"
    private const val KEY_GAPLESS = "gapless_playback"
    private const val KEY_CROSSFADE = "crossfade_sec"
    private const val KEY_SYSTEM_EQ = "system_wide_eq"

    val TEN_BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    val BUILT_IN_PRESETS: List<PowerampEqPreset> = listOf(
        PowerampEqPreset("Flat", 0f, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        PowerampEqPreset("Bass & Treble", -1.5f, listOf(5.5f, 4.5f, 2.5f, 0.5f, -1.0f, -0.5f, 1.5f, 3.5f, 5.0f, 5.5f)),
        PowerampEqPreset("Rock", -1.0f, listOf(4.0f, 3.0f, 1.5f, -1.0f, -1.5f, 0.5f, 2.5f, 3.5f, 4.0f, 3.5f)),
        PowerampEqPreset("Vocal", 0f, listOf(-2.0f, -1.5f, 0f, 2.0f, 3.5f, 4.0f, 3.0f, 1.5f, 0f, -1.0f)),
        PowerampEqPreset("Electronic", -2.0f, listOf(6.0f, 5.0f, 2.0f, 0f, -1.5f, 1.0f, 2.5f, 4.0f, 5.0f, 4.5f)),
        PowerampEqPreset("Classical", 0f, listOf(2.5f, 2.0f, 1.0f, 0f, 0f, 0f, 0.5f, 1.5f, 2.5f, 3.0f)),
        PowerampEqPreset("Jazz", 0f, listOf(2.0f, 1.5f, 1.0f, 1.5f, -1.0f, -1.0f, 0.5f, 1.5f, 2.5f, 2.5f)),
        PowerampEqPreset("Loudness", -1.5f, listOf(5.0f, 4.0f, 1.5f, 0f, -1.0f, 0f, 1.0f, 3.0f, 4.5f, 4.0f)),
    )

    private val _state = MutableStateFlow(PowerampState())
    val state: StateFlow<PowerampState> = _state.asStateFlow()

    fun load(context: Context): PowerampState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val presetName = prefs.getString(KEY_PRESET, "Flat") ?: "Flat"
        val preset = BUILT_IN_PRESETS.firstOrNull { it.name == presetName } ?: BUILT_IN_PRESETS.first()
        val loaded = PowerampState(
            eqEnabled = prefs.getBoolean(KEY_EQ_ENABLED, true),
            activePresetName = preset.name,
            preampDb = prefs.getFloat(KEY_PREAMP, preset.preampDb).coerceIn(-12f, 12f),
            bandsDb = preset.bandsDb,
            bassKnob = prefs.getFloat(KEY_BASS, 0f).coerceIn(0f, 100f),
            trebleKnob = prefs.getFloat(KEY_TREBLE, 0f).coerceIn(0f, 100f),
            limiterEnabled = prefs.getBoolean(KEY_LIMITER, true),
            gaplessPlayback = prefs.getBoolean(KEY_GAPLESS, true),
            crossfadeSeconds = prefs.getFloat(KEY_CROSSFADE, 0f).coerceIn(0f, 15f),
            systemWideEqEnabled = prefs.getBoolean(KEY_SYSTEM_EQ, true),
        )
        _state.value = loaded
        return loaded
    }

    fun applyPreset(context: Context, presetName: String) {
        val preset = BUILT_IN_PRESETS.firstOrNull { it.name.equals(presetName, ignoreCase = true) } ?: return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESET, preset.name)
            .putFloat(KEY_PREAMP, preset.preampDb)
            .apply()
        _state.value = _state.value.copy(
            activePresetName = preset.name,
            preampDb = preset.preampDb,
            bandsDb = preset.bandsDb,
        )
    }

    fun assignPresetToOutput(context: Context, route: AudioOutputRoute, presetName: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("route_preset_${route.key}", presetName).apply()
    }

    fun presetForOutput(context: Context, route: AudioOutputRoute): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("route_preset_${route.key}", null)

    private val AUTO_EQ_FILTER = Regex(
        """Filter\s+\d+:\s+ON\s+(PK|LSC|HSC)\s+Fc\s+([\d.]+)\s+Hz\s+Gain\s+([+-]?[\d.]+)\s+dB\s+Q\s+([\d.]+)""",
        RegexOption.IGNORE_CASE,
    )

    /** Parses standard AutoEQ ParametricEQ.txt headphone profiles (Poweramp Equalizer compatible). */
    fun parseAutoEqProfile(text: String): List<ParametricBand> =
        text.lineSequence()
            .mapNotNull { line ->
                val m = AUTO_EQ_FILTER.find(line.trim()) ?: return@mapNotNull null
                val type = when (m.groupValues[1].uppercase()) {
                    "LSC" -> ParametricFilterType.LOW_SHELF
                    "HSC" -> ParametricFilterType.HIGH_SHELF
                    else -> ParametricFilterType.PEAK
                }
                val freq = m.groupValues[2].toFloatOrNull() ?: return@mapNotNull null
                val gain = m.groupValues[3].toFloatOrNull() ?: return@mapNotNull null
                val q = m.groupValues[4].toFloatOrNull() ?: 1.41f
                ParametricBand(frequencyHz = freq, gainDb = gain.coerceIn(-15f, 15f), qFactor = q.coerceIn(0.1f, 18f), type = type)
            }
            .toList()
}
