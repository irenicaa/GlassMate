package pro.irenica.glass.platform.notifications

import pro.irenica.glass.shared.notifications.NotificationData

data class NotificationId(val packageName: String, val id: Int) {
    constructor(notification: NotificationData) : this(notification.packageName, notification.id)
}
