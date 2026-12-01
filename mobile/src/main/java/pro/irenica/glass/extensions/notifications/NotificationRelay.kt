package pro.irenica.glass.extensions.notifications

import android.service.notification.StatusBarNotification
import pro.irenica.glass.shared.notifications.NotificationData
import java.util.concurrent.CopyOnWriteArraySet

internal data class NotificationSnapshot(
    val systemNotification: StatusBarNotification,
    val change: NotificationData.Action,
)

internal object NotificationRelay {
    private val receivers = CopyOnWriteArraySet<(NotificationSnapshot) -> Unit>()

    fun subscribe(receiver: (NotificationSnapshot) -> Unit) { receivers += receiver }
    fun unsubscribe(receiver: (NotificationSnapshot) -> Unit) { receivers -= receiver }
    fun publish(snapshot: NotificationSnapshot) { receivers.forEach { it(snapshot) } }
}
