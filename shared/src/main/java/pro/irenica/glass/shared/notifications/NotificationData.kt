package pro.irenica.glass.shared.notifications

import pro.irenica.glass.shared.BinaryData
import java.io.Serializable

class NotificationActionData(
    @JvmField val index: Int,
    @JvmField val title: String,
    @JvmField val allowsReply: Boolean
) : Serializable

class NotificationCommand @JvmOverloads constructor(
    @JvmField val notificationKey: String,
    @JvmField val action: Action,
    @JvmField val actionIndex: Int = -1,
    @JvmField val replyText: String? = null
) : Serializable {
    enum class Action { Dismiss, Execute }
}

class NotificationData : Serializable {
    enum class Action { Posted, Removed }
    enum class DeliveryMode { Silent, Sound }

    class Message : Serializable {
        @JvmField var sender: String? = null
        @JvmField var text: String? = null
        @JvmField var time: Long = 0
        @JvmField var senderIcon: BinaryData? = null
    }

    @JvmField var action: Action = Action.Posted
    @JvmField var deliveryMode: DeliveryMode = DeliveryMode.Silent
    @JvmField var id: Int = 0
    @JvmField var postedTime: Long = 0
    @JvmField var isOngoing: Boolean = false
    @JvmField var isGroupConversation: Boolean = false

    @JvmField var notificationKey: String? = null
    @JvmField var packageName: String = ""
    @JvmField var appName: String? = null
    @JvmField var title: String? = null
    @JvmField var text: String? = null
    @JvmField var tickerText: String? = null
    @JvmField var conversationTitle: String? = null

    @JvmField var icon: BinaryData? = null
    @JvmField var image: BinaryData? = null
    @JvmField var messages: MutableList<Message> = ArrayList()
    @JvmField var availableActions: MutableList<NotificationActionData> = ArrayList()
}
