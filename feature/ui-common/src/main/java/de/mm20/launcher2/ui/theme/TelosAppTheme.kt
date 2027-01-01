package de.mm20.launcher2.ui.theme

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import de.mm20.launcher2.ui.component.LocalGlassSurface
import de.mm20.launcher2.ui.component.ProvidePerAppFontScale
import de.mm20.launcher2.ui.component.VirtualAppTheme
import de.mm20.launcher2.ui.locals.LocalDarkTheme

/**
 * How a Telos app window backs its content. Decided once by the host
 * ([TelosAppTheme] for activities, [TelosAppSurfaceHost] for embedded pages);
 * nested chrome (scaffold top bar, [VirtualAppTheme]) reads
 * [LocalTelosAppSurface] instead of adding its own backing layer.
 */
enum class TelosAppSurface {
    /** Frosted wallpaper glass backing, applied exactly once by the host. */
    WallpaperGlass,

    /** Solid theme surface; no wallpaper, no glass backing anywhere below. */
    Opaque,

    /** No backing at all; the window/wallpaper shows through untouched. */
    Transparent,
}

/** Who owns the status/navigation bar icon appearance for this window. */
enum class TelosStatusBarPolicy {
    /** This host sets light/dark bar icons from the resolved theme. */
    Auto,

    /** Leave the bars to the enclosing host (embedded launcher pages). */
    Inherit,
}

/** Surface chosen by the nearest Telos host; null outside any host (legacy callers). */
val LocalTelosAppSurface = compositionLocalOf<TelosAppSurface?> { null }

/**
 * Window setup for a Telos app activity. Call in `onCreate` before `setContent`,
 * with the same [surface] later passed to [TelosAppTheme], so the first frame
 * already has the right edge-to-edge/wallpaper configuration.
 */
fun Activity.enableTelosWindow(surface: TelosAppSurface = TelosAppSurface.WallpaperGlass) {
    WindowCompat.enableEdgeToEdge(window)
    when (surface) {
        TelosAppSurface.WallpaperGlass, TelosAppSurface.Transparent -> {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        }
        TelosAppSurface.Opaque -> {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        }
    }
}

/**
 * Canonical theme host for Telos app activities: a thin wrapper over
 * [LauncherTheme] that additionally owns, exactly once, the app [surface]
 * backing, the [statusBar] policy and the per-app font scale ([fontScaleKey]).
 * Callers must not wrap content in `VirtualAppTheme`, status-bar effects or
 * `ProvidePerAppFontScale` again below this host.
 */
@Composable
fun TelosAppTheme(
    surface: TelosAppSurface = TelosAppSurface.WallpaperGlass,
    statusBar: TelosStatusBarPolicy = TelosStatusBarPolicy.Auto,
    fontScaleKey: String? = null,
    loadingContent: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    LauncherTheme(
        // Opaque windows never sample the wallpaper; the other surfaces keep
        // the frosted-glass backdrop available for chrome.
        wallpaperGlass = surface != TelosAppSurface.Opaque,
        statusBar = statusBar,
        loadingContent = loadingContent,
    ) {
        // LauncherTheme already applied the status-bar policy above.
        TelosAppSurfaceHost(
            surface = surface,
            statusBar = TelosStatusBarPolicy.Inherit,
            fontScaleKey = fontScaleKey,
            content = content,
        )
    }
}

/**
 * Surface/font-scale host for Telos apps embedded in an already-themed window
 * (e.g. a launcher page), where nesting [LauncherTheme] would double-apply
 * theme, font scale and status-bar handling. Defaults to
 * [TelosStatusBarPolicy.Inherit]: the enclosing window owns the bars.
 */
@Composable
fun TelosAppSurfaceHost(
    surface: TelosAppSurface = TelosAppSurface.WallpaperGlass,
    statusBar: TelosStatusBarPolicy = TelosStatusBarPolicy.Inherit,
    fontScaleKey: String? = null,
    content: @Composable () -> Unit,
) {
    if (statusBar == TelosStatusBarPolicy.Auto) {
        val darkTheme = LocalDarkTheme.current
        val view = LocalView.current
        val window = (view.context as? Activity)?.window
        if (!view.isInEditMode && window != null) {
            SideEffect {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    CompositionLocalProvider(LocalTelosAppSurface provides surface) {
        ProvidePerAppFontScale(fontScaleKey) {
            when (surface) {
                TelosAppSurface.WallpaperGlass -> VirtualAppTheme(content)
                TelosAppSurface.Opaque -> CompositionLocalProvider(
                    // Backing is already provided here: nested VirtualAppTheme /
                    // VirtualAppWindow must not add a glass layer over it.
                    LocalGlassSurface provides true,
                    LocalOnWallpaper provides false,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 1f)),
                    ) { content() }
                }
                TelosAppSurface.Transparent -> content()
            }
        }
    }
}
