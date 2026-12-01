package pro.irenica.glass.host.notifications

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.google.android.glass.timeline.LiveCard
import pro.irenica.glass.host.BroadcastingStopMenuActivity
import pro.irenica.glass.host.HostService
import pro.irenica.glass.platform.notifications.NotificationController
import pro.irenica.glass.platform.notifications.NotificationId
import pro.irenica.glass.shared.notifications.NotificationData

@SuppressLint("UnspecifiedRegisterReceiverFlag")
class NotificationsCardController(private val service: HostService) : BroadcastReceiver() {
    private val ongoing = LinkedHashMap<NotificationId, LiveCard>()
    private var latestCard: LiveCard? = null

    init { service.registerReceiver(this, IntentFilter(ACTION_DISMISS)) }

    @Synchronized fun onNotificationUpdate(notification: NotificationData) {
        val isNew = NotificationController.instance.onNotificationUpdate(notification)
        val key = NotificationId(notification)
        when (notification.action) {
            NotificationData.Action.Removed -> removeOngoing(key)
            NotificationData.Action.Posted -> if (notification.isOngoing) showOngoing(key, notification)
                else { removeOngoing(key); showLatest(notification, isNew) }
        }
    }

    private fun showOngoing(key: NotificationId, notification: NotificationData) {
        val card = ongoing[key] ?: LiveCard(service, "ongoing:${key}").also {
            it.setAction(dismissAction(key.toString()))
            ongoing[key] = it
        }
        card.setViews(NotificationViewBuilder.buildView(service, notification).getRemoteViews())
        if (!card.isPublished) card.publish(LiveCard.PublishMode.REVEAL)
    }

    private fun showLatest(notification: NotificationData, navigate: Boolean) {
        val card = latestCard ?: LiveCard(service, LATEST_CARD).also { latestCard = it }
        val dismissible = NotificationController.instance.getDismissibleNotifications()
        card.setViews(NotificationViewBuilder.buildView(service, notification)
            .showStackIndicator(dismissible.size > 1).getRemoteViews())
        card.setAction(if (dismissible.size > 1) listAction() else dismissAction(LATEST_CARD))
        if (!card.isPublished) card.publish(LiveCard.PublishMode.REVEAL) else if (navigate) card.navigate()
    }

    private fun listAction(): PendingIntent = PendingIntent.getActivity(
        service, LIST_REQUEST, Intent(service, NotificationsActivity::class.java), 0)

    private fun dismissAction(cardId: String): PendingIntent = BroadcastingStopMenuActivity.createIntent(
        service, Intent(ACTION_DISMISS).setPackage(service.packageName).putExtra(EXTRA_CARD_ID, cardId))

    private fun removeOngoing(key: NotificationId) {
        ongoing.remove(key)?.let { if (it.isPublished) it.unpublish() }
        NotificationController.instance.dismissNotification(key)
    }

    @Synchronized fun clearNotifications() {
        latestCard?.let { if (it.isPublished) it.unpublish() }
        latestCard = null
        ongoing.values.forEach { if (it.isPublished) it.unpublish() }
        ongoing.clear()
        NotificationController.instance.reset()
    }

    fun remove() { runCatching { service.unregisterReceiver(this) }; clearNotifications() }

    override fun onReceive(context: Context?, intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_CARD_ID) ?: return
        if (id == LATEST_CARD) {
            latestCard?.let { if (it.isPublished) it.unpublish() }
            latestCard = null
            return
        }
        ongoing.entries.firstOrNull { it.key.toString() == id }?.key?.let(::removeOngoing)
    }

    private companion object {
        const val ACTION_DISMISS = "pro.irenica.glass.host.action.DISMISS_CARD"
        const val EXTRA_CARD_ID = "pro.irenica.glass.extra.CARD_ID"
        const val LATEST_CARD = "notifications.latest"
        const val LIST_REQUEST = 5201
    }
}
