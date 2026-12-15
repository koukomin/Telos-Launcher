package de.mm20.launcher2.notifications

import android.app.Service
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import de.mm20.launcher2.permissions.PermissionsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

class NotificationService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val connectionGeneration = AtomicLong(0L)
    @Volatile
    private var connected = false
    @Volatile
    private var connectJob: Job? = null
    @Volatile
    private var rankingJob: Job? = null

    private val notificationRepository: NotificationRepository by inject()

    private val permissionsManager: PermissionsManager by inject()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return Service.START_STICKY
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val generation = connectionGeneration.incrementAndGet()
        connected = true
        permissionsManager.reportNotificationListenerState(true)
        instance = WeakReference(this)

        connectJob?.cancel()
        connectJob = scope.launch {
            val statusBarNotifications = getNotifications().sortedBy { it.postTime }
            val ranking = Ranking()
            val rankingMap = currentRanking

            val notifications = statusBarNotifications.map {
                rankingMap.getRanking(it.key, ranking)
                Notification(it, ranking)
            }

            if (connected && connectionGeneration.get() == generation) {
                notificationRepository.setNotifications(notifications)
            }
        }
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        super.onNotificationRankingUpdate(rankingMap)
        val generation = connectionGeneration.get()
        if (!connected) return
        rankingJob?.cancel()
        rankingJob = scope.launch {
            if (!connected || connectionGeneration.get() != generation) return@launch
            notificationRepository.updateNotifications { current ->
                if (!connected || connectionGeneration.get() != generation) {
                    emptyList()
                } else {
                    val ranking = Ranking()
                    current.map {
                        rankingMap?.getRanking(it.key, ranking)
                        Notification(it, ranking)
                    }
                }
            }
        }
    }

    private fun getNotifications(): Array<StatusBarNotification> {
        return try {
            activeNotifications
        } catch (e: SecurityException) {
            emptyArray()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        super.onNotificationRemoved(sbn)
        if (!connected) return
        notificationRepository.onNotificationRemoved(sbn.key)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        super.onNotificationPosted(sbn, rankingMap)
        if (!connected) return

        val ranking = Ranking()
        rankingMap.getRanking(sbn.key, ranking)
        val notification = Notification(sbn, ranking)

        notificationRepository.onNotificationPosted(notification)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        connectionGeneration.incrementAndGet()
        connectJob?.cancel()
        rankingJob?.cancel()
        permissionsManager.reportNotificationListenerState(false)
        notificationRepository.setNotifications(emptyList())
    }

    companion object {
        private var instance: WeakReference<NotificationService>? = null
        internal fun getInstance(): NotificationService? {
            return instance?.get()
        }
    }
}