package de.mm20.launcher2.ui.webappspanel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale
import de.mm20.launcher2.data.customattrs.CustomIcon
import de.mm20.launcher2.icons.DynamicLauncherIcon
import de.mm20.launcher2.icons.IconService
import de.mm20.launcher2.icons.LauncherIconRenderSettings
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.preferences.ui.WebAppBrowsingSettings
import de.mm20.launcher2.preferences.ui.WebAppsPanelSettings
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.ui.settings.webapps.WebAppIconPickerTarget
import de.mm20.launcher2.ui.webapp.WebAppProfiles
import de.mm20.launcher2.webappshortcuts.WebAppShortcutRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Shared business logic for the Web Apps Panel, used both by the in-panel edit mode
 * ([de.mm20.launcher2.ui.launcher.scaffold.components.WebAppsPanelComponent]) and the dedicated
 * settings screen - kept out of either ViewModel so the two don't duplicate it.
 */
class WebAppsPanelManager internal constructor(
    private val context: Context,
    private val webAppsPanelSettings: WebAppsPanelSettings,
    private val searchableRepository: SavableSearchableRepository,
    private val webAppShortcutRepository: WebAppShortcutRepository,
    private val iconService: IconService,
    private val browsingSettings: WebAppBrowsingSettings,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // Panel membership used to live in a DataStore key list (webAppsPanelItems); the unified
        // Web Apps model moved it onto each shortcut's own showInPanel flag, but shortcuts saved
        // before that change deserialize with showInPanel = false - without this reconciliation,
        // everything the user had put on the panel silently vanished from it. One-shot: applies
        // the legacy list onto the flags, then clears it so it never runs again.
        scope.launch {
            val legacyKeys = webAppsPanelSettings.items.first()
            if (legacyKeys.isEmpty()) return@launch
            val shortcuts = webAppShortcutRepository.search("", false).first()
            for ((index, key) in legacyKeys.withIndex()) {
                val shortcut = shortcuts.firstOrNull { it.key == key } ?: continue
                if (!shortcut.showInPanel) {
                    webAppShortcutRepository.update(
                        shortcut = shortcut,
                        label = shortcut.label,
                        url = shortcut.url,
                        iconUri = shortcut.iconUri,
                        faviconUrl = shortcut.faviconUrl,
                        rendererPackage = shortcut.rendererPackage,
                        showInGrid = shortcut.showInGrid,
                        showInPanel = true,
                        order = index,
                        iconSource = shortcut.iconSource,
                        customCss = shortcut.customCss,
                        notificationsEnabled = shortcut.notificationsEnabled,
                    )
                }
            }
            webAppsPanelSettings.setItems(emptyList())
        }
    }

    // Visibility overrides placement without erasing the saved panel order.
    private val visibleShortcuts = searchableRepository.get(
        includeTypes = listOf("webappshortcut"),
        minVisibility = de.mm20.launcher2.searchable.VisibilityLevel.Default,
    ).map { it.filterIsInstance<WebAppShortcut>() }

    /** The panel's web app shortcuts, resolved and restored to the configured order. */
    val items: Flow<List<WebAppShortcut>> = visibleShortcuts
        .map { shortcuts ->
            shortcuts.filter { it.showInPanel }
                .sortedBy { it.order }
        }

    /** Registered web apps that are not on the panel yet - what the panel's edit mode offers to add. */
    val availableToAdd: Flow<List<WebAppShortcut>> = visibleShortcuts
        .map { shortcuts ->
            shortcuts.filterNot { it.showInPanel }
                .sortedBy { it.label.lowercase() }
        }

    /** Persists [orderedShortcuts]' positions as each shortcut's panel order. */
    fun setOrder(orderedShortcuts: List<WebAppShortcut>) {
        for ((index, shortcut) in orderedShortcuts.withIndex()) {
            if (shortcut.order == index) continue
            webAppShortcutRepository.update(
                shortcut = shortcut,
                label = shortcut.label,
                url = shortcut.url,
                iconUri = shortcut.iconUri,
                faviconUrl = shortcut.faviconUrl,
                rendererPackage = shortcut.rendererPackage,
                showInGrid = shortcut.showInGrid,
                showInPanel = shortcut.showInPanel,
                order = index,
                iconSource = shortcut.iconSource,
                customCss = shortcut.customCss,
                notificationsEnabled = shortcut.notificationsEnabled,
            )
        }
    }

    /**
     * Permanently deletes [shortcut]: removes it from the searchable database (search, grid and
     * panel all read from it), drops its key from every folder and deletes its custom icon file.
     */
    fun delete(shortcut: WebAppShortcut) {
        webAppShortcutRepository.delete(shortcut)
        // Drops this web app's isolated cookies and site data
        WebAppProfiles.delete(shortcut)
        scope.launch {
            val groups = browsingSettings.groups.first()
            if (groups.any { it.appKeys.contains(shortcut.key) }) {
                browsingSettings.setGroups(groups.map { it.copy(appKeys = it.appKeys - shortcut.key) })
            }
            shortcut.iconUri?.let { path ->
                // Only delete files we created ourselves, never an arbitrary uri.
                if (path.startsWith(context.filesDir.absolutePath)) File(path).delete()
            }
        }
    }

    fun remove(shortcut: WebAppShortcut) {
        webAppShortcutRepository.update(shortcut, shortcut.label, shortcut.url, shortcut.iconUri, shortcut.faviconUrl, shortcut.rendererPackage, shortcut.showInGrid, false, shortcut.order, shortcut.iconSource, shortcut.customCss, shortcut.notificationsEnabled)
    }

    fun addExisting(shortcut: WebAppShortcut) {
        scope.launch {
            webAppShortcutRepository.update(
                shortcut, shortcut.label, shortcut.url, shortcut.iconUri, shortcut.faviconUrl,
                shortcut.rendererPackage, shortcut.showInGrid, true, nextOrder(), shortcut.iconSource,
                shortcut.customCss, shortcut.notificationsEnabled,
            )
        }
    }

    fun createAndAdd(
        label: String,
        url: String,
        iconUri: String?,
        faviconUrl: String?,
        rendererPackage: String?,
        customCss: String? = null,
        notificationsEnabled: Boolean = false,
        adBlockMode: WebAppShortcut.AdBlockMode = WebAppShortcut.AdBlockMode.Global,
        cookieOptions: WebAppShortcut.CookieOptions = WebAppShortcut.CookieOptions(),
    ) {
        scope.launch {
            webAppShortcutRepository.create(
                label = label,
                url = url,
                iconUri = iconUri,
                faviconUrl = faviconUrl,
                rendererPackage = rendererPackage,
                showInGrid = true,
                showInPanel = true,
                order = nextOrder(),
                iconSource = WebAppShortcut.IconSource.Website,
                customCss = customCss,
                notificationsEnabled = notificationsEnabled,
                adBlockMode = adBlockMode,
                cookieOptions = cookieOptions,
            )
        }
    }

    /** Order value that places a newly added shortcut at the end of the panel. */
    private suspend fun nextOrder(): Int = (items.first().maxOfOrNull { it.order } ?: -1) + 1

    fun update(
        existing: WebAppShortcut,
        label: String,
        url: String,
        iconUri: String?,
        faviconUrl: String?,
        rendererPackage: String?,
    ): WebAppShortcut {
        return webAppShortcutRepository.update(
            shortcut = existing,
            label = label,
            url = url,
            iconUri = iconUri,
            faviconUrl = faviconUrl,
            rendererPackage = rendererPackage,
            showInGrid = existing.showInGrid,
            showInPanel = existing.showInPanel,
            order = existing.order,
            iconSource = existing.iconSource,
            customCss = existing.customCss,
            notificationsEnabled = existing.notificationsEnabled,
        )
    }

    suspend fun findFavicon(url: String): String? = webAppShortcutRepository.findFavicon(url)

    suspend fun importIcon(uri: Uri, sizePx: Int): String? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, "webappshortcut_${UUID.randomUUID()}")
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(sizePx)
            .scale(Scale.FIT)
            .build()
        val drawable = context.imageLoader.execute(request).drawable ?: return@withContext null
        val bitmap = drawable.toBitmap()
        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        file.absolutePath
    }

    /** Rasterizes an icon-pack/system-icon pick from [de.mm20.launcher2.ui.common.IconPicker] into
     * a permanent PNG file, the same way [importIcon] does for an imported photo - so a web app
     * shortcut's `iconUri` can point at it just like any other custom icon. Baked with fixed
     * neutral colors rather than the current theme's, since this file is a one-time static
     * snapshot: baking today's theme colors into it would freeze them in place, defeating the
     * point of a themed icon for any icon-pack entry that relies on live theming. */
    suspend fun exportIconPackIcon(customIcon: CustomIcon?, sizePx: Int): String? = withContext(Dispatchers.IO) {
        val resolved = iconService.resolveCustomIcon(WebAppIconPickerTarget, sizePx, customIcon).first()
            ?: return@withContext null
        val staticIcon = when (resolved) {
            is StaticLauncherIcon -> resolved
            is DynamicLauncherIcon -> resolved.getIcon(System.currentTimeMillis())
        }
        val bitmap = staticIcon.render(
            LauncherIconRenderSettings(
                size = sizePx,
                fgThemeColor = android.graphics.Color.BLACK,
                bgThemeColor = android.graphics.Color.WHITE,
                fgTone = 10,
                bgTone = 90,
            )
        )
        val file = File(context.filesDir, "webappshortcut_${UUID.randomUUID()}")
        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        file.absolutePath
    }
}
