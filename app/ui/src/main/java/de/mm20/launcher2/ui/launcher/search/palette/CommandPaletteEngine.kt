package de.mm20.launcher2.ui.launcher.search.palette

import android.content.Context
import android.content.Intent
import android.widget.Toast
import de.mm20.launcher2.appmanagement.StaleApkCleaner
import de.mm20.launcher2.base.TelosMemoryTrimmer
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.ui.notes.Note
import de.mm20.launcher2.ui.notes.NotesStore
import de.mm20.launcher2.ui.settings.SettingsActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

object CommandPaletteEngine : KoinComponent {
    private val freezeManager: FreezeManager by inject()
    private val notesStore: NotesStore by inject()

    data class CommandItem(
        val id: String,
        val title: String,
        val subtitle: String,
        val iconRes: Int,
        val execute: (Context, String?) -> Unit,
    )

    fun getCommands(context: Context): List<CommandItem> {
        return listOf(
            CommandItem(
                id = "freeze",
                title = "> freeze (παγωμα)",
                subtitle = "Re-freeze all thawed Telos candidate apps in background",
                iconRes = de.mm20.launcher2.base.R.drawable.lock_24px,
            ) { ctx, _ ->
                CoroutineScope(Dispatchers.IO).launch {
                    val count = freezeManager.restoreFrozenApps()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ctx, "Re-froze $count thawed apps", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            CommandItem(
                id = "note",
                title = "> note <text> (σημειωση)",
                subtitle = "Save a quick timestamped note directly to Telos Notes",
                iconRes = de.mm20.launcher2.base.R.drawable.edit_24px,
            ) { ctx, arg ->
                if (arg.isNullOrBlank()) {
                    Toast.makeText(ctx, "Usage: > note <your text>", Toast.LENGTH_SHORT).show()
                    return@CommandItem
                }
                CoroutineScope(Dispatchers.IO).launch {
                    notesStore.load()
                    notesStore.save(
                        Note(
                            id = System.currentTimeMillis().toString(),
                            title = "Command Note",
                            body = arg,
                            color = 0,
                            pinned = false,
                            archived = false,
                            trashed = false,
                            labels = java.util.Collections.emptyList(),
                            createdAt = System.currentTimeMillis(),
                            modifiedAt = System.currentTimeMillis(),
                        )
                    )
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ctx, "Note saved successfully!", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            CommandItem(
                id = "clean",
                title = "> clean (καθαρισμος)",
                subtitle = "Purge stale APK installers and trim memory caches",
                iconRes = de.mm20.launcher2.base.R.drawable.delete_24px,
            ) { ctx, _ ->
                CoroutineScope(Dispatchers.IO).launch {
                    val freed = StaleApkCleaner.purgeStaleApks(ctx)
                    TelosMemoryTrimmer.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
                    val formatted = android.text.format.Formatter.formatFileSize(ctx, freed)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(ctx, "Cleaned cache! Freed $formatted", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            CommandItem(
                id = "tor",
                title = "> tor",
                subtitle = "Open Telos Network Tor routing control center",
                iconRes = de.mm20.launcher2.base.R.drawable.settings_24px,
            ) { ctx, _ ->
                ctx.startActivity(
                    Intent(ctx, SettingsActivity::class.java)
                        .putExtra(SettingsActivity.EXTRA_ROUTE, SettingsActivity.ROUTE_NETWORK)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            CommandItem(
                id = "dns",
                title = "> dns",
                subtitle = "Open Telos Network DNS & Private DNS control center",
                iconRes = de.mm20.launcher2.base.R.drawable.settings_24px,
            ) { ctx, _ ->
                ctx.startActivity(
                    Intent(ctx, SettingsActivity::class.java)
                        .putExtra(SettingsActivity.EXTRA_ROUTE, SettingsActivity.ROUTE_NETWORK)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            CommandItem(
                id = "firewall",
                title = "> firewall",
                subtitle = "Open Telos Network Firewall rules & Shizuku kernel control",
                iconRes = de.mm20.launcher2.base.R.drawable.lock_24px,
            ) { ctx, _ ->
                ctx.startActivity(
                    Intent(ctx, SettingsActivity::class.java)
                        .putExtra(SettingsActivity.EXTRA_ROUTE, SettingsActivity.ROUTE_NETWORK)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
        )
    }

    fun parseAndExecute(context: Context, rawQuery: String): Boolean {
        val trimmed = rawQuery.trim()
        if (!trimmed.startsWith(">") && !trimmed.startsWith("/")) return false
        val cmdPart = trimmed.substring(1).trim()
        val spaceIdx = cmdPart.indexOf(' ')
        val cmd = if (spaceIdx > 0) cmdPart.substring(0, spaceIdx).lowercase() else cmdPart.lowercase()
        val arg = if (spaceIdx > 0) cmdPart.substring(spaceIdx + 1).trim() else null

        val commands: List<CommandItem> = getCommands(context)
        val matched: CommandItem? = when (cmd) {
            "freeze", "παγωμα", "freeze now" -> commands.find { it.id == "freeze" }
            "note", "σημειωση" -> {
                val base: CommandItem? = commands.find { it.id == "note" }
                if (base != null) CommandItem(base.id, base.title, base.subtitle, base.iconRes) { ctx, _ -> base.execute(ctx, arg) } else null
            }
            "clean", "καθαρισμος" -> commands.find { it.id == "clean" }
            "tor" -> commands.find { it.id == "tor" }
            "dns" -> commands.find { it.id == "dns" }
            "firewall" -> commands.find { it.id == "firewall" }
            else -> null
        }

        if (matched != null) {
            matched.execute(context, arg)
            return true
        }
        return false
    }
}
