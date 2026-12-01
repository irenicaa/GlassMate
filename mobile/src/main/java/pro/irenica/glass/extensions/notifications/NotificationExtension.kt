package pro.irenica.glass.extensions.notifications

import pro.irenica.glass.core.GlassService
import pro.irenica.glass.shared.notifications.NotificationData
import pro.irenica.glass.shared.notifications.NotificationData.DeliveryMode
import pro.irenica.glass.shared.notifications.NotificationsAPI
import pro.irenica.glass.shared.notifications.NotificationCommand
import pro.irenica.glass.shared.rpc.RPCMessage
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap
import pro.irenica.glass.logging.ALog

class NotificationExtension(private val service: GlassService) {

    private val log = ALog()
    private val active = ConcurrentHashMap<String, StatusBarNotification>()
    private var subscribed = false
    private val receiver: (NotificationSnapshot) -> Unit = ::forward

    private fun forward(snapshot: NotificationSnapshot) {
        val systemNotification = snapshot.systemNotification
        if (snapshot.change == NotificationData.Action.Posted) active[systemNotification.key] = systemNotification
        else active.remove(systemNotification.key)
        val notificationData = NotificationMapper.map(service, snapshot.change, systemNotification)

        notificationData.deliveryMode = DeliveryMode.Sound
        service.send(RPCMessage(NotificationsAPI.ID, notificationData))
        log.d(TAG, "Notification forwarded: ${logDetails(notificationData)}")
    }

    fun start() {
        if (subscribed) return
        NotificationRelay.subscribe(receiver)
        subscribed = true
        log.i(TAG, "Notification extension started")
    }

    fun stop() {
        if (!subscribed) return
        NotificationRelay.unsubscribe(receiver)
        subscribed = false
        active.clear()
        log.i(TAG, "Notification extension stopped")
    }

    fun onCommand(command: NotificationCommand) {
        if (command.action == NotificationCommand.Action.Dismiss) {
            if (!NotificationService.dismiss(command.notificationKey)) {
                log.w(TAG, "Notification listener unavailable: ${command.notificationKey}")
            }
        } else if (command.action == NotificationCommand.Action.Execute) {
            val sbn=active[command.notificationKey] ?: return
            val action=sbn.notification.actions?.getOrNull(command.actionIndex) ?: return
            val fillIn=Intent()
            val inputs=action.remoteInputs
            if(!inputs.isNullOrEmpty()) {
                val text=command.replyText?.takeIf{it.isNotBlank()} ?: return
                val values=Bundle(); inputs.forEach{values.putCharSequence(it.resultKey,text)}
                RemoteInput.addResultsToIntent(inputs,fillIn,values)
            }
            runCatching { action.actionIntent.send(service,0,fillIn) }
                .onFailure { log.e(TAG,"Notification action failed",it) }
        }
    }

    companion object {
        private const val TAG = "NotificationExtension"

        private fun logDetails(value: NotificationData): String = buildString {
            append("package=").append(value.packageName)
            append(", id=").append(value.id)
            append(", change=").append(value.action.name)
            append(", ongoing=").append(value.isOngoing)
        }
    }

}
