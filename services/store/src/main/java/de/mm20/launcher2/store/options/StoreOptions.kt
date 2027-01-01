package de.mm20.launcher2.store.options

import android.content.Context
import de.mm20.launcher2.comms.remote.SecretBox
import de.mm20.launcher2.store.StoreSnapshot
import de.mm20.launcher2.store.model.StoreItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Settings of one tracked app (what Obtainium calls the additional settings of an app). */
@Serializable
data class ItemOptions(
    /** Only tell that a new version exists, never download or install it */
    val trackOnly: Boolean = false,
    /** Stay on the installed version: no update is offered */
    val pinned: Boolean = false,
    /** A version the user chose to ignore */
    val skippedVersion: String? = null,
    /** Not checked and not updated by the background check */
    val excludeFromBackground: Boolean = false,
    /** Do not look for updates, either in the background or when checking manually */
    val checkForUpdates: Boolean = true,
    /** A label to group apps */
    val category: String = "",
    val note: String = "",
    /** null follows the existing global setting; discovered/imported apps start explicitly disabled. */
    val autoUpdate: Boolean? = null,
    val ignoreAudioFocusLoss: Boolean = false,
    val muteAppAudio: Boolean = false,
    val blockWifi: Boolean = false,
    val blockMobileData: Boolean = false,
)

/** Settings of the Store as a whole. */
@Serializable
data class GlobalOptions(
    /** Hours between background checks, 0 switches the background check off */
    val checkIntervalHours: Int = 6,
    val wifiOnly: Boolean = true,
    val notifyUpdates: Boolean = true,
    /** Background updates only with explicitly selected, authorized noninteractive Shizuku (including auto). */
    val autoInstall: Boolean = true,
    /** Run up to three Store updates concurrently instead of one at a time */
    val parallelUpdates: Boolean = true,
    val updateFrozenApps: Boolean = true,
    /** session, shizuku, root, auto, or external:<component>. */
    val installer: String = "session",
    /**
     * When updating a frozen Play Store app, if Telos Network VPN is on, block that app's
     * internet until the user opens it again.
     */
    val playUpdateBlockNetwork: Boolean = true,
    /** Raises the GitHub limit from 60 to 5000 requests per hour; optional */
    val githubToken: String = "",
    val lastCheckMillis: Long = 0,
    /** Legacy preference retained for decoding only; every downgrade requires explicit per-APK authorization. */
    val allowDowngrade: Boolean = false,
    /** Opt in to checking installed non-Play package IDs against supported public repositories. */
    val autoDiscoverInstalled: Boolean = false,
)

/**
 * The per-app and global settings of the Store. Kept in the app's private storage (not in the
 * database), so adding a setting never needs a database migration.
 */
class StoreOptions(context: Context) {
    private companion object {
        const val TOKEN_KEY = "github_token_enc"
    }

    private val prefs = context.applicationContext.getSharedPreferences("store_options", Context.MODE_PRIVATE)
    private val json = de.mm20.launcher2.serialization.Json.Lenient

    private val _items = MutableStateFlow(loadItems())
    val items: StateFlow<Map<String, ItemOptions>> = _items

    private val _global = MutableStateFlow(loadGlobal())
    val global: StateFlow<GlobalOptions> = _global

    private fun loadItems(): Map<String, ItemOptions> {
        val map = HashMap<String, ItemOptions>()
        for ((key, value) in prefs.all) {
            if (!key.startsWith("item:") || value !is String) continue
            runCatching { json.decodeFromString(ItemOptions.serializer(), value) }
                .onSuccess { map[key.removePrefix("item:")] = it }
        }
        return map
    }

    /**
     * The GitHub token is never stored in the "global" JSON: it is encrypted with the Android Keystore
     * ([SecretBox]) under its own key. A plain token from an older version is encrypted on first read and
     * the plain value is deleted.
     */
    private fun loadGlobal(): GlobalOptions {
        val stored = runCatching { json.decodeFromString(GlobalOptions.serializer(), prefs.getString("global", "") ?: "") }
            .getOrDefault(GlobalOptions())
        val legacy = stored.githubToken
        if (legacy.isNotEmpty()) {
            // migration: encrypt first, delete the plain value only when the encrypted one is in place
            val enc = encryptOrNull(legacy)
            if (enc != null) {
                prefs.edit()
                    .putString(TOKEN_KEY, enc)
                    .putString("global", json.encodeToString(GlobalOptions.serializer(), stored.copy(githubToken = ""))).apply()
            }
            // when encryption is not possible the token stays as it was and is used from memory
            return stored
        }
        val token = SecretBox.decrypt(prefs.getString(TOKEN_KEY, "") ?: "")
        return stored.copy(githubToken = token)
    }

    private fun encryptOrNull(plain: String): String? =
        runCatching { SecretBox.encrypt(plain).takeIf { it.isNotEmpty() } }.getOrNull()

    @Synchronized
    internal fun snapshot(tracked: List<StoreItem>): StoreSnapshot {
        val ids = tracked.mapTo(HashSet()) { it.id }
        return StoreSnapshot(
            tracked,
            _items.value.filterKeys(ids::contains),
            _global.value.copy(githubToken = "", lastCheckMillis = 0),
        )
    }

    @Synchronized
    internal fun restoreSnapshot(snapshot: StoreSnapshot) {
        val global = snapshot.global.copy(githubToken = _global.value.githubToken, lastCheckMillis = 0)
        val editor = prefs.edit()
        for (key in prefs.all.keys) if (key.startsWith("item:")) editor.remove(key)
        for ((id, item) in snapshot.options) {
            editor.putString("item:$id", json.encodeToString(ItemOptions.serializer(), item))
        }
        editor.putString("global", json.encodeToString(GlobalOptions.serializer(), global.copy(githubToken = "")))
        check(editor.commit()) { "Could not persist Store settings" }
        _items.value = snapshot.options
        _global.value = global
    }

    fun item(id: String): ItemOptions = _items.value[id] ?: ItemOptions()

    @Synchronized
    fun update(id: String, change: (ItemOptions) -> ItemOptions) {
        val next = change(item(id))
        prefs.edit().putString("item:$id", json.encodeToString(ItemOptions.serializer(), next)).apply()
        _items.value = _items.value + (id to next)
    }

    @Synchronized
    fun remove(id: String) {
        prefs.edit().remove("item:$id").apply()
        _items.value = _items.value - id
    }

    @Synchronized
    fun updateGlobal(change: (GlobalOptions) -> GlobalOptions) {
        val next = change(_global.value)
        val editor = prefs.edit().putString("global", json.encodeToString(GlobalOptions.serializer(), next.copy(githubToken = "")))
        if (next.githubToken.isEmpty()) {
            editor.remove(TOKEN_KEY)
        } else {
            val enc = encryptOrNull(next.githubToken)
            // never plaintext: when encryption fails the token is only kept for this session
            if (enc != null) editor.putString(TOKEN_KEY, enc) else editor.remove(TOKEN_KEY)
        }
        editor.apply()
        _global.value = next
    }
}
