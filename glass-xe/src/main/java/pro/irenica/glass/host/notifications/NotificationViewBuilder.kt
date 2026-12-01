package pro.irenica.glass.host.notifications

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import com.google.android.glass.widget.CardBuilder
import pro.irenica.glass.shared.BinaryData
import pro.irenica.glass.shared.notifications.NotificationData
import java.text.DateFormat

object NotificationViewBuilder {
    @JvmStatic
    fun buildView(context: Context, notification: NotificationData): CardBuilder {
        val card = CardBuilder(context, notification.cardLayout())
            .setText(notification.displayText())
            .setFootnote(notification.appName ?: notification.packageName)
            .setTimestamp(notification.displayTime())

        notification.icon.toBitmap()?.let { icon ->
            card.setIcon(icon)
            if (notification.image == null && notification.messages.isEmpty()) card.addImage(icon)
        }

        notification.image.toBitmap()?.let(card::addImage)
            ?: notification.messages.asSequence()
                .mapNotNull { it.senderIcon.toBitmap() }
                .take(MAX_MOSAIC_IMAGES)
                .forEach(card::addImage)

        return card
    }

    private fun NotificationData.cardLayout(): CardBuilder.Layout = when {
        image?.bytes != null -> CardBuilder.Layout.CAPTION
        icon?.bytes != null || messages.isNotEmpty() -> CardBuilder.Layout.COLUMNS
        else -> CardBuilder.Layout.TEXT
    }

    private fun NotificationData.displayText(): String = buildString {
        conversationTitle?.takeIf(String::isNotBlank)?.let {
            append(it)
            append('\n')
            if (isGroupConversation) title?.let { heading -> append(heading).append(": ") }
        } ?: title?.takeIf(String::isNotBlank)?.let { append(it).append('\n') }

        if (messages.isEmpty()) {
            text?.let(::append)
        } else {
            messages.forEachIndexed { index, message ->
                if (index > 0) append('\n')
                val showSender = isGroupConversation || message.sender != title
                if (showSender) message.sender?.let { append(it).append(": ") }
                append(message.text.orEmpty())
            }
        }
    }.trim()

    private fun NotificationData.displayTime(): CharSequence = DateUtils.formatSameDayTime(
        postedTime,
        System.currentTimeMillis(),
        DateFormat.MEDIUM,
        DateFormat.DEFAULT,
    )

    private fun BinaryData?.toBitmap(): Bitmap? {
        val content = this?.bytes ?: return null
        if (content.isEmpty()) return null
        return BitmapFactory.decodeByteArray(content, 0, content.size)
    }

    private const val MAX_MOSAIC_IMAGES = 5
}
