package pro.irenica.glass.extensions.notifications

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.graphics.createBitmap
import pro.irenica.glass.R
import pro.irenica.glass.shared.notifications.NotificationActionData
import pro.irenica.glass.shared.notifications.NotificationData
import pro.irenica.glass.utility.toPngBinaryData

object NotificationMapper {
    fun map(context: Context, event: NotificationData.Action, source: StatusBarNotification): NotificationData {
        val result = NotificationData().apply {
            action = event
            id = source.id
            notificationKey = source.key
            packageName = source.packageName
            postedTime = source.postTime
            isOngoing = source.isOngoing
            appName = context.applicationLabel(source.packageName)
        }
        if (event === NotificationData.Action.Removed) return result

        val notification = source.notification
        result.readText(notification.extras)
        result.readActions(context, notification)
        result.readConversation(context, notification.extras)
        result.tickerText = notification.tickerText?.toString()
        result.icon = context.bestNotificationIcon(notification, source.packageName)?.toPngBinaryData()
        result.image = context.notificationPicture(notification.extras, source.packageName)?.toPngBinaryData()
        return result
    }

    private fun Context.applicationLabel(packageName: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    private fun NotificationData.readText(extras: Bundle) {
        title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            isGroupConversation = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        }
    }

    private fun NotificationData.readActions(context: Context, notification: Notification) {
        notification.actions.orEmpty().forEachIndexed { index, action ->
            availableActions += NotificationActionData(
                index,
                action.title?.toString() ?: context.getString(R.string.notification_action),
                !action.remoteInputs.isNullOrEmpty(),
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun NotificationData.readConversation(context: Context, extras: Bundle) {
        extras.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty().filterIsInstance<Bundle>().forEach { bundle ->
            val message = NotificationData.Message().apply {
                text = bundle.getCharSequence("text")?.toString()
                time = bundle.getLong("time")
            }
            val sender = bundle.get("sender_person")
            val senderIcon: Icon? = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && sender is Person -> {
                    message.sender = sender.name?.toString()
                    sender.icon
                }
                sender is Bundle -> {
                    message.sender = sender.getCharSequence("name")?.toString()
                    sender.getParcelable("icon")
                }
                else -> { message.sender = bundle.getCharSequence("sender")?.toString(); null }
            }
            message.senderIcon = senderIcon?.toBitmap(context, packageName)?.toPngBinaryData()
            messages += message
        }
    }

    @Suppress("DEPRECATION")
    private fun Context.bestNotificationIcon(notification: Notification, packageName: String): Bitmap? {
        val extras = notification.extras
        val candidates = listOfNotNull(
            notification.largeIcon,
            extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap,
            extras.getParcelable("android.largeIcon.big") as? Bitmap,
        )
        candidates.firstOrNull { !it.isRecycled }?.let { return it }

        val iconCandidates = listOfNotNull(
            notification.getLargeIcon(), notification.smallIcon,
            extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Icon,
            extras.getParcelable(Notification.EXTRA_SMALL_ICON) as? Icon,
        )
        iconCandidates.firstNotNullOfOrNull { it.toBitmap(this, packageName) }?.let { return it }

        if (notification.icon != 0) runCatching {
            createPackageContext(packageName, 0).getDrawable(notification.icon)?.toBitmap()
        }.getOrNull()?.let { return it }
        return runCatching { packageManager.getApplicationIcon(packageName).toBitmap() }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun Context.notificationPicture(extras: Bundle, packageName: String): Bitmap? {
        val value = extras.getParcelable<android.os.Parcelable>(Notification.EXTRA_PICTURE)
            ?: extras.getParcelable("android.pictureIcon")
        return when (value) {
            is Bitmap -> value.takeUnless(Bitmap::isRecycled)
            is Icon -> value.toBitmap(this, packageName)
            else -> null
        }
    }

    private fun Icon.toBitmap(context: Context, packageName: String): Bitmap? =
        runCatching { loadDrawable(context.createPackageContext(packageName, 0)) }.getOrNull()?.toBitmap()
            ?: runCatching { loadDrawable(context) }.getOrNull()?.toBitmap()

    fun Drawable.toBitmap(): Bitmap {
        if (this is BitmapDrawable && !bitmap.isRecycled && bitmap.width in 1..256 && bitmap.height in 1..256) return bitmap
        val width = intrinsicWidth.takeIf { it > 0 } ?: DEFAULT_ICON_SIZE
        val height = intrinsicHeight.takeIf { it > 0 } ?: DEFAULT_ICON_SIZE
        val scale = minOf(1f, MAX_ICON_SIZE.toFloat() / maxOf(width, height))
        return createBitmap(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            setBounds(0, 0, canvas.width, canvas.height)
            draw(canvas)
        }
    }

    private const val DEFAULT_ICON_SIZE = 96
    private const val MAX_ICON_SIZE = 192
}
