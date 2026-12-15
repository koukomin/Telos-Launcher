package de.mm20.launcher2.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update


class NotificationRepository {
    private val _notifications: MutableStateFlow<List<Notification>> = MutableStateFlow(
        emptyList()
    )

    val notifications: Flow<List<Notification>> = _notifications

    internal fun setNotifications(notifications: List<Notification>) {
        _notifications.value = notifications
    }

    internal fun getNotifications(): List<Notification> = _notifications.value

    internal fun updateNotifications(transform: (List<Notification>) -> List<Notification>) {
        _notifications.update(transform)
    }

    internal fun onNotificationPosted(notification: Notification) {
        _notifications.update { current ->
            current.filter { !isEqual(it, notification) } + notification
        }
    }

    internal fun onNotificationRemoved(key: String) {
        _notifications.update { current ->
            current.filter { it.key != key }
        }
    }

    private fun isEqual(
        notification1: Notification,
        notification2: Notification
    ): Boolean {
        return notification1.key == notification2.key
    }

    fun cancelNotification(notification: Notification) {
        NotificationService.getInstance()?.cancelNotification(notification.key)
    }

}