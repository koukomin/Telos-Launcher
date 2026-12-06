package de.mm20.launcher2.appmanagement

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import de.mm20.launcher2.freeze.FreezeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class BrowserAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isEnabled: Boolean,
    val isFrozen: Boolean = false,
)

object TelosLinkRouter {

    fun discoverBrowsers(context: Context, freezeManager: FreezeManager, knownPackages: Set<String>): List<BrowserAppInfo> {
        val pm = context.packageManager
        val sampleIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.MATCH_DIRECT_BOOT_AWARE or
                PackageManager.MATCH_DIRECT_BOOT_UNAWARE

        val resolveInfos = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(sampleIntent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(sampleIntent, flags)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val foundPackages = resolveInfos.mapNotNull { it.activityInfo?.packageName }.toSet()
        val allPackages = (foundPackages + knownPackages) - context.packageName

        val browserList = mutableListOf<BrowserAppInfo>()
        for (pkg in allPackages) {
            try {
                val appInfo = pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS)
                val label = appInfo.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: pkg
                val icon = appInfo.loadIcon(pm)
                val isFrozen = freezeManager.isFrozen(pkg) || !appInfo.enabled
                browserList.add(BrowserAppInfo(packageName = pkg, label = label, icon = icon, isEnabled = appInfo.enabled, isFrozen = isFrozen))
            } catch (_: PackageManager.NameNotFoundException) {
                // Package uninstalled
            }
        }
        return browserList.sortedBy { it.label }
    }

    suspend fun openUrlInPackage(
        context: Context,
        freezeManager: FreezeManager,
        packageName: String,
        url: String,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            if (freezeManager.isFrozen(packageName)) {
                freezeManager.unfreeze(listOf(packageName), fromUser = false)
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    suspend fun expandRedirectUrl(urlStr: String): String = withContext(Dispatchers.IO) {
        try {
            var currentUrl = urlStr
            var redirects = 0
            while (redirects < 5) {
                val conn = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: break
                conn.instanceFollowRedirects = false
                conn.requestMethod = "HEAD"
                conn.connectTimeout = 3000
                conn.readTimeout = 3000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android; Mobile)")
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: break
                    currentUrl = if (location.startsWith("http://") || location.startsWith("https://")) {
                        location
                    } else {
                        URL(URL(currentUrl), location).toString()
                    }
                    redirects++
                } else {
                    break
                }
            }
            TelosUrlSanitizer.sanitizeUrl(currentUrl)
        } catch (_: Exception) {
            TelosUrlSanitizer.sanitizeUrl(urlStr)
        }
    }
}
