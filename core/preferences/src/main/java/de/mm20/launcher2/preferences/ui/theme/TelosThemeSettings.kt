package de.mm20.launcher2.preferences.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Persistence for the theme engine: a dedicated typed DataStore holding one
 * [TelosThemePrefs] JSON document.
 *
 * Why not the main LauncherDataStore / UiSettings group: its schema lives outside
 * this batch and adding fields there needs a coordinated change (backup/restore,
 * snapshot groups). A separate store keeps style switching self-contained, cannot
 * corrupt existing preferences, and can be folded into UiSettings later behind
 * this same API. No new dependency: `:core:preferences` already has
 * `api(libs.androidx.datastore)` (core, typed) + kotlinx-serialization-json.
 *
 * Writes mirror the existing settings pattern (e.g. CommsSettings): fire-and-forget
 * setters for UI call sites, plus suspend variants when the caller must wait.
 * Reads are a [Flow], so `LauncherTheme` recomposes on change — style switches
 * apply immediately, without process/Activity restart.
 */
class TelosThemeSettings internal constructor(
    private val dataStore: DataStore<TelosThemePrefs>,
    private val scope: CoroutineScope,
) {
    constructor(context: Context) : this(
        dataStore = DataStoreFactory.create(
            serializer = TelosThemePrefsSerializer,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = {
                File(context.applicationContext.filesDir, "datastore/telos_theme_style.json")
                    .also { it.parentFile?.mkdirs() }
            },
        ),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    /** Current prefs; corrupt/unreadable file falls back to defaults instead of crashing. */
    val prefs: Flow<TelosThemePrefs> = dataStore.data
        .catch { e -> if (e is IOException) emit(TelosThemePrefs()) else throw e }
        .distinctUntilChanged()

    fun setStyle(style: TelosThemeStyle) = update { it.withStyle(style) }
    fun setAccentMode(mode: TelosAccentMode) = update { it.copy(accentMode = mode) }
    fun setAccentSeed(argb: Long) = update {
        it.copy(accentMode = TelosAccentMode.Static, accentSeedArgb = argb)
    }
    fun setDarkVariant(variant: TelosDarkVariant) = update { it.copy(darkVariant = variant) }
    fun setGlassEnabled(enabled: Boolean) = update { it.copy(glassEnabled = enabled) }

    fun update(transform: (TelosThemePrefs) -> TelosThemePrefs) {
        scope.launch { updateAndWait(transform) }
    }

    suspend fun updateAndWait(transform: (TelosThemePrefs) -> TelosThemePrefs) {
        runCatching { dataStore.updateData(transform) }
    }
}

private object TelosThemePrefsSerializer : Serializer<TelosThemePrefs> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val defaultValue: TelosThemePrefs = TelosThemePrefs()

    override suspend fun readFrom(input: InputStream): TelosThemePrefs =
        runCatching {
            val text = input.readBytes().decodeToString()
            if (text.isBlank()) defaultValue else json.decodeFromString(text)
        }.getOrDefault(defaultValue)

    override suspend fun writeTo(t: TelosThemePrefs, output: OutputStream) {
        output.write(json.encodeToString(TelosThemePrefs.serializer(), t).encodeToByteArray())
    }
}

/**
 * Process-wide single instance. DataStore forbids two active instances for the same
 * file, and the Koin module that would own this lives outside this batch, so the
 * engine resolves through here (LauncherTheme + Settings picker share the instance).
 * Can be replaced by a Koin `single { TelosThemeSettings(androidContext()) }` later
 * without API changes for callers that already hold the instance.
 */
object TelosThemeSettingsProvider {
    @Volatile private var instance: TelosThemeSettings? = null

    fun get(context: Context): TelosThemeSettings =
        instance ?: synchronized(this) {
            instance ?: TelosThemeSettings(context.applicationContext).also { instance = it }
        }
}
