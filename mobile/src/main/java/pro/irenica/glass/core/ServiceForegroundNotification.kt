package pro.irenica.glass.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import pro.irenica.glass.R
import pro.irenica.glass.shared.device.BatteryStatusData
import pro.irenica.glass.ui.MainActivity

internal class ServiceForegroundNotification(private val service: Service) {
    private val manager = service.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun installChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        manager.getNotificationChannel(CHANNEL_ID)?.let { existing ->
            if (existing.importance > NotificationManager.IMPORTANCE_LOW || existing.shouldVibrate()) {
                manager.deleteNotificationChannel(CHANNEL_ID)
            }
        }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                service.getString(R.string.glassmate_service_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).also {
                it.setShowBadge(false)
                it.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                it.enableVibration(false)
                it.setSound(null, null)
            },
        )
    }

    fun show(name: String?, battery: BatteryStatusData?) {
        manager.notify(NOTIFICATION_ID, build(name, battery))
    }

    fun build(name: String?, battery: BatteryStatusData?): Notification {
        val text = if (name == null) {
            service.getString(R.string.connection_waiting)
        } else {
            val suffix = battery?.let { " (${if (it.isCharging) "⚡" else ""}${it.level}%)" }.orEmpty()
            service.getString(R.string.connection_linked_device, name) + suffix
        }
        return NotificationCompat.Builder(service, CHANNEL_ID)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(service.getString(R.string.glassmate_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .addAction(R.drawable.ic_baseline_stop_24, service.getString(R.string.action_stop_service), stopIntent())
            .build()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        service,
        OPEN_APP_REQUEST,
        Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag(),
    )

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        service,
        STOP_REQUEST,
        Intent(service, GlassService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag(),
    )

    private fun mutabilityFlag() = PendingIntent.FLAG_IMMUTABLE

    companion object {
        const val CHANNEL_ID = "glassmate_connection"
        const val NOTIFICATION_ID = 10_101
        const val ACTION_STOP = "pro.irenica.glass.action.STOP_SERVICE"
        private const val OPEN_APP_REQUEST = 41
        private const val STOP_REQUEST = 42

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.glassmate_service_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ))
            }
        }
    }
}
