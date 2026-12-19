package de.mm20.launcher2.ui.webapp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.preferences.ui.WebAppBrowsingSettings
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.searchable.VisibilityLevel
import de.mm20.launcher2.ui.applock.WebAppLockActivity
import de.mm20.launcher2.webapp.WebAppLockLaunchContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.koin.java.KoinJavaComponent
import java.util.UUID
import java.util.concurrent.TimeUnit

internal object WebAppPageWatch {
    fun eligible(shortcut: WebAppShortcut): Boolean =
        canPostWebAppNotification(shortcut, shortcut.url) && target(shortcut.url) != null

    fun target(address: String) = address.takeIf { it.length <= 2048 }?.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty()
    }?.newBuilder()?.fragment(null)?.build()

    private fun prefs(context: Context) =
        context.getSharedPreferences("telos_web_app_page_watch", Context.MODE_PRIVATE)

    fun enabled(context: Context, key: String): Boolean = token(context, key) != null
    fun token(context: Context, key: String): String? = prefs(context).getString("watch:$key", null)
    fun digest(context: Context, key: String, token: String): String? =
        prefs(context).getString("digest:$key", null)?.takeIf { it.startsWith("$token:") }?.substringAfter(':')
    @Synchronized
    fun saveDigest(context: Context, key: String, token: String, value: String) {
        if (token(context, key) == token) prefs(context).edit().putString("digest:$key", "$token:$value").apply()
    }

    @Synchronized
    fun setEnabled(context: Context, shortcut: WebAppShortcut, enabled: Boolean) {
        val key = shortcut.key
        val work = WorkManager.getInstance(context)
        val name = "telos-web-watch:$key"
        if (!enabled) {
            prefs(context).edit().remove("watch:$key").remove("digest:$key").apply()
            work.cancelUniqueWork(name)
            return
        }
        if (!eligible(shortcut)) return
        val token = UUID.randomUUID().toString()
        val request = PeriodicWorkRequestBuilder<WebAppPageWatchWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true).build())
            .setInputData(workDataOf("key" to key, "token" to token, "address" to shortcut.url))
            .build()
        prefs(context).edit().putString("watch:$key", token).remove("digest:$key").apply()
        work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
    }
}

/** Fetches only the explicitly enabled public page, with no WebView profile or redirect. */
class WebAppPageWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val key = inputData.getString("key") ?: return@withContext Result.success()
        val token = inputData.getString("token") ?: return@withContext Result.success()
        val address = inputData.getString("address") ?: return@withContext Result.success()
        val url = WebAppPageWatch.target(address) ?: return@withContext Result.success()
        val app = applicationContext
        suspend fun current(): WebAppShortcut? {
            if (WebAppPageWatch.token(app, key) != token) return null
            val koin = KoinJavaComponent.getKoin()
            val saved = koin.get<SavableSearchableRepository>()
            val shortcut = saved.getByKeys(listOf(key)).first().singleOrNull() as? WebAppShortcut ?: return null
            if (!canPostWebAppNotification(shortcut, address) ||
                saved.getVisibility(shortcut).first() != VisibilityLevel.Default ||
                key in koin.get<AppLockSettings>().lockedWebAppShortcuts.first()
            ) return null
            val settings = koin.get<WebAppBrowsingSettings>()
            if (settings.groupsEnabled.first() &&
                settings.groups.first().firstOrNull { key in it.appKeys }?.notificationsEnabled == false
            ) return null
            return shortcut
        }
        try {
            current() ?: return@withContext Result.success()
            val digest = client.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build())
                .execute().use { response ->
                    if (response.isSuccessful) pageWatchDigest(response.body) else null
                } ?: return@withContext Result.success()
            val shortcut = current() ?: return@withContext Result.success()
            val last = WebAppPageWatch.digest(app, key, token)
            if (last != null && last != digest) postPageChange(shortcut)
            WebAppPageWatch.saveDigest(app, key, token, digest)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the old baseline on temporary network, repository or permission failures.
        }
        Result.success()
    }

    private fun postPageChange(shortcut: WebAppShortcut) {
        val app = applicationContext
        val manager = NotificationManagerCompat.from(app)
        if (!manager.areNotificationsEnabled()) return
        val channel = "web_app_notifications"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(channel, app.getString(I18nR.string.notification_channel_web_apps), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val intent = Intent(app, WebAppLockActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.Builder().scheme("telos-webapp-page-watch").authority(app.packageName).appendPath(shortcut.key).build()
            putExtra(WebAppLockLaunchContract.EXTRA_KEY, shortcut.key)
            putExtra(WebAppLockLaunchContract.EXTRA_URL, shortcut.url)
            putExtra(WebAppLockLaunchContract.EXTRA_LABEL, shortcut.labelOverride ?: shortcut.label)
            putExtra(WebAppLockLaunchContract.EXTRA_CUSTOM_CSS, shortcut.customCss)
        }
        val pending = PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(app, channel)
            .setSmallIcon(BaseR.drawable.language_24px)
            .setContentTitle(shortcut.labelOverride ?: shortcut.label)
            .setContentText(app.getString(I18nR.string.store_play_update_available))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify("telos.webapp.page-watch:${shortcut.key}", 0, notification)
    }

    private companion object {
        val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(20, TimeUnit.SECONDS).build()
    }
}

private const val MAX_PAGE_BYTES = 512L * 1024

internal fun pageWatchDigest(body: ResponseBody): String? {
    val type = body.contentType()
    if (type?.type != "text" || type.subtype !in setOf("html", "plain")) return null
    val source = body.source()
    if (source.request(MAX_PAGE_BYTES + 1) || source.buffer.size == 0L) return null
    return source.buffer.sha256().hex()
}
