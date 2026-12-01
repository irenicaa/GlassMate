package pro.irenica.glass.extensions.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings as AndroidSettings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import pro.irenica.glass.core.GlassService.Companion.isRunning
import pro.irenica.glass.core.Settings as GlassSettings
import pro.irenica.glass.logging.ALog
import pro.irenica.glass.shared.notifications.NotificationData

class NotificationService : NotificationListenerService() {
    private lateinit var preferences: GlassSettings
    private val log = ALog()

    override fun onCreate() {
        super.onCreate()
        activeListener = this
        preferences = GlassSettings(this)
    }

    override fun onDestroy() {
        if (activeListener === this) activeListener = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        forward(sbn, NotificationData.Action.Posted)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        forward(sbn, NotificationData.Action.Removed)
    }

    private fun forward(notification: StatusBarNotification, action: NotificationData.Action) {
        if (!isRunning(this) || !preferences.isNotificationsEnabled) return
        if (!preferences.isNotificationPackageAllowed(notification.packageName)) return
        if (preferences.isMediaNotificationsIgnored && notification.isMediaPlayback()) return

        log.d(LOG_TAG, "Forwarding notification from ${notification.packageName}")
        NotificationRelay.publish(NotificationSnapshot(notification, action))
    }

    companion object {
        private const val LOG_TAG = "NotificationService"

        @Volatile
        private var activeListener: NotificationService? = null

        fun dismiss(key: String): Boolean {
            val listener = activeListener ?: return false
            listener.cancelNotification(key)
            return true
        }

        fun isEnabled(context: Context): Boolean {
            val configured = AndroidSettings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            return configured
                .split(':')
                .mapNotNull(ComponentName::unflattenFromString)
                .any { it.packageName == context.packageName }
        }
    }
}

private fun StatusBarNotification.isMediaPlayback(): Boolean {
    val source = notification ?: return false
    val metadata = source.extras
    return metadata?.get(Notification.EXTRA_MEDIA_SESSION) != null ||
        metadata?.getString(Notification.EXTRA_TEMPLATE) == "android.app.Notification\$MediaStyle" ||
        source.category == Notification.CATEGORY_TRANSPORT
}
