package pro.irenica.glass.platform.notifications

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import pro.irenica.glass.shared.notifications.NotificationData

class NotificationController private constructor() {
    private val active = MutableStateFlow<List<NotificationData>>(emptyList())
    val notifications = active.asStateFlow()

    @Synchronized
    fun onNotificationUpdate(notification: NotificationData): Boolean {
        val previous = active.value
        val position = previous.indexOfFirst { it.sameIdentityAs(notification) }
        val isNew = notification.action == NotificationData.Action.Posted && position < 0
        active.value = when (notification.action) {
            NotificationData.Action.Removed -> previous.filterNot { it.sameIdentityAs(notification) }
            NotificationData.Action.Posted -> previous.toMutableList().apply {
                if (position < 0) add(notification) else this[position] = notification
            }
        }
        return isNew
    }

    fun onServiceConnected() = reset()

    fun dismissNotification(target: NotificationId) {
        active.value = active.value.filterNot {
            it.packageName == target.packageName && it.id == target.id
        }
    }

    fun reset() {
        active.value = emptyList()
    }

    private fun NotificationData.sameIdentityAs(other: NotificationData) =
        packageName == other.packageName && id == other.id

    companion object {
        @JvmStatic val instance = NotificationController()
    }
}
