package de.mm20.launcher2.keepasstl

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import de.mm20.launcher2.security.SecretString
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CredentialSuggestion(val id: UUID, val title: String)

class KeepassKeyboardBridge internal constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("telos_keepass_keyboard", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()

    private data class Entry(
        val id: UUID,
        val packageName: String,
        val title: String,
        val username: EntryValue?,
        val password: EntryValue.Encrypted?,
    )

    private var entries = emptyList<Entry>()
    private var session = KeyboardVaultSession()
    private var expiry: Job? = null

    init {
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) lock()
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    val enabled: Boolean get() = prefs.getBoolean("enabled", true)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("enabled", enabled).apply()
        lock()
    }

    fun hasConfiguredVault() = prefs.getString("vault_uri", null) != null

    fun configureVault(uri: Uri): Boolean {
        if (uri.scheme != "content") return false
        val old = prefs.getString("vault_uri", null)
        if (old == uri.toString()) return true
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            return false
        }
        prefs.edit().putString("vault_uri", uri.toString()).apply()
        lock()
        return true
    }

    @Synchronized
    fun isUnlocked(): Boolean = session.isUnlocked(SystemClock.elapsedRealtime())

    /** The caller authenticates through a private Activity before supplying the database password. */
    suspend fun unlock(password: SecretString): Boolean {
        val uri = prefs.getString("vault_uri", null) ?: return false
        val version = changes.value
        val matches = try {
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                    KeePassDatabaseManager.openDatabase(stream, password)?.content?.group?.let(::collectEntries)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return false
        synchronized(this) {
            if (version != changes.value || !enabled) return false
            entries = matches
            session = KeyboardVaultSession.open(SystemClock.elapsedRealtime())
            expiry?.cancel()
            expiry = scope.launch {
                delay(KeyboardVaultSession.TTL_MS)
                lock()
            }
            changes.value++
            return true
        }
    }

    @Synchronized
    fun lock() {
        expiry?.cancel()
        expiry = null
        entries = emptyList()
        session = KeyboardVaultSession()
        changes.value++
    }

    @Synchronized
    fun suggestions(packageName: String, field: CredentialField): List<CredentialSuggestion> {
        if (!isUnlocked() || packageName == context.packageName) return emptyList()
        return entries.asSequence().filter { it.packageName == packageName && it.value(field) != null }
            .take(20).map { CredentialSuggestion(it.id, it.title) }.toList()
    }

    /** Re-check expiry, package and field while resolving the secret for this one commit. */
    @Synchronized
    fun commit(packageName: String, field: CredentialField, id: UUID, send: (CharSequence) -> Boolean): Boolean {
        if (!isUnlocked() || !enabled || packageName == context.packageName) return false
        val value = entries.firstOrNull { it.id == id && it.packageName == packageName }?.value(field) ?: return false
        val chars = value.content.toCharArray()
        return try {
            SecretString(chars).use { secret ->
                chars.fill('\u0000')
                secret.useSecret { send(java.nio.CharBuffer.wrap(it)) }
            }
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun Entry.value(field: CredentialField): EntryValue? =
        if (field == CredentialField.Username) username else password

    private fun collectEntries(root: Group): List<Entry> = buildList {
        val groups = ArrayDeque<Group>()
        groups.add(root)
        while (groups.isNotEmpty()) {
            val group = groups.removeLast()
            groups.addAll(group.groups)
            for (record in group.entries) {
                val fields = record.fields
                val matched = matchedAndroidPackage(fields["AndroidPackage"]?.content, fields.url?.content, context.packageName)
                    ?: continue
                add(Entry(
                    record.uuid,
                    matched,
                    (fields.title as? EntryValue.Plain)?.content?.take(64).orEmpty(),
                    fields.userName?.takeUnless { it.isEmpty() },
                    (fields.password as? EntryValue.Encrypted)?.takeUnless { it.isEmpty() },
                ))
            }
        }
    }
}
