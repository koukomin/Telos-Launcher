package de.mm20.launcher2.ui.applock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideCompositionLocals
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import de.mm20.launcher2.ui.theme.enableTelosWindow
import de.mm20.launcher2.webapp.WebAppLaunchContract
import de.mm20.launcher2.webapp.WebAppLockLaunchContract
import de.mm20.launcher2.webappshortcuts.CustomTabsBrowsers
import org.koin.android.ext.android.inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The biometric prompt for a locked web app shortcut, redirected into from
 * [de.mm20.launcher2.webappshortcuts.WebAppShortcutImpl.launch] (see [WebAppLockLaunchContract]).
 * Unlike [AppLockActivity], this is reached directly from the user's own tap on the shortcut (in
 * our own foreground Activity) rather than a background foreground-app watcher, so there's no
 * BAL restriction to work around and no overlay needed - a plain Activity launch is enough.
 *
 * Resolves the saved lock before dispatching to Custom Tabs or the embedded WebView.
 */
class WebAppLockActivity : BaseActivity() {

    private val appLockSettings: AppLockSettings by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTelosWindow(TelosAppSurface.Opaque)

        val url = intent.getStringExtra(WebAppLockLaunchContract.EXTRA_URL)
        val label = intent.getStringExtra(WebAppLockLaunchContract.EXTRA_LABEL)
        val key = intent.getStringExtra(WebAppLockLaunchContract.EXTRA_KEY)
        if (url == null || label == null || key == null) {
            finish()
            return
        }
        val repository: de.mm20.launcher2.searchable.SavableSearchableRepository by inject()

        onBackPressedDispatcher.addCallback(this) {
            finish()
        }

        lifecycleScope.launch {
            try {
                // Pinned intents can predate the user's selection of a protected renderer.
                val saved = repository.getByKeys(listOf(key)).first().singleOrNull() as? de.mm20.launcher2.search.WebAppShortcut
                    ?: return@launch finish()
                val rendererPackage = saved.rendererPackage
                if (key !in appLockSettings.lockedWebAppShortcuts.first()) {
                    openShortcut(key, saved.url, label, rendererPackage, saved.customCss, authenticated = false)
                    finish()
                    return@launch
                }
                val lockMethod = appLockSettings.lockMethod.first()
                setContent {
                    ProvideCompositionLocals {
                        TelosAppTheme(surface = TelosAppSurface.Opaque) {
                            AppLockGateScreen(
                                appLabel = label,
                                lockMethod = lockMethod,
                                onUnlocked = {
                                    openShortcut(key, saved.url, label, rendererPackage, saved.customCss, authenticated = true)
                                    finish()
                                },
                                onCancelled = { finish() },
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                finish() // Fail closed when the persisted lock cannot be read.
            }
        }
    }

    private fun openShortcut(key: String, url: String, label: String, rendererPackage: String?, customCss: String?, authenticated: Boolean) {
        if (rendererPackage != null && !de.mm20.launcher2.search.WebReader.reserved(rendererPackage) &&
            CustomTabsBrowsers.isInstalled(this, rendererPackage) &&
            CustomTabsBrowsers.isCustomTabsSupported(this, rendererPackage)
        ) {
            try {
                val customTabsIntent = CustomTabsIntent.Builder().build()
                customTabsIntent.intent.setPackage(rendererPackage)
                customTabsIntent.launchUrl(this, url.toUri())
                return
            } catch (e: ActivityNotFoundException) {
                // Fall through to the embedded WebView below.
            }
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClassName(packageName, WebAppLaunchContract.ACTIVITY_CLASS_NAME)
            putExtra(WebAppLaunchContract.EXTRA_KEY, key)
            putExtra(WebAppLaunchContract.EXTRA_URL, url)
            putExtra(WebAppLaunchContract.EXTRA_LABEL, label)
            putExtra(WebAppLaunchContract.EXTRA_CUSTOM_CSS, customCss)
            if (authenticated) putExtra(WEB_APP_AUTH_GRANT, WebAppOpenGrants.issue(key))
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        tryStartActivity(intent)
    }
}
