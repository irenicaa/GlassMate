package pro.irenica.glass.host.notifications

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.View
import android.view.ViewGroup
import com.google.android.glass.widget.CardBuilder
import com.google.android.glass.widget.CardScrollAdapter
import com.google.android.glass.widget.CardScrollView
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.notifications.NotificationActionData
import pro.irenica.glass.shared.notifications.NotificationCommand
import pro.irenica.glass.shared.notifications.NotificationData
import pro.irenica.glass.shared.notifications.NotificationsAPI
import pro.irenica.glass.shared.rpc.RPCMessage

class NotificationActionsActivity : Activity() {
    private lateinit var cards: CardScrollView
    private lateinit var notification: NotificationData
    private var replyAction: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notification = selectedNotification ?: run {
            finish()
            return
        }
        val actions = notification.availableActions.toList()
        cards = CardScrollView(this).apply {
            adapter = ActionCards(actions)
            setOnItemClickListener { _, _, position, _ -> select(actions.getOrNull(position)) }
        }
        setContentView(cards)
    }

    override fun onResume() {
        super.onResume()
        cards.activate()
    }

    override fun onPause() {
        cards.deactivate()
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REPLY_REQUEST) return
        val reply = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (resultCode == RESULT_OK && !reply.isNullOrBlank()) {
            send(NotificationCommand.Action.Execute, replyAction ?: return, reply)
        }
        finish()
    }

    private fun select(action: NotificationActionData?) {
        if (action == null) {
            send(NotificationCommand.Action.Dismiss)
            finish()
            return
        }
        if (!action.allowsReply) {
            send(NotificationCommand.Action.Execute, action.index)
            finish()
            return
        }
        replyAction = action.index
        val recognizer = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, action.title)
        }
        runCatching { startActivityForResult(recognizer, REPLY_REQUEST) }
            .onFailure { finish() }
    }

    private fun send(action: NotificationCommand.Action, index: Int = 0, reply: String? = null) {
        messageSink?.send(
            RPCMessage(
                NotificationsAPI.ID,
                NotificationCommand(notification.notificationKey.orEmpty(), action, index, reply)
            )
        )
    }

    private inner class ActionCards(private val items: List<NotificationActionData>) : CardScrollAdapter() {
        override fun getCount(): Int = items.size + 1
        override fun getItem(position: Int): Any? = items.getOrNull(position)
        override fun getPosition(item: Any?): Int = items.indexOf(item).coerceAtLeast(0)
        override fun getView(position: Int, recycled: View?, parent: ViewGroup?): View =
            CardBuilder(this@NotificationActionsActivity, CardBuilder.Layout.TEXT)
                .setText(items.getOrNull(position)?.title ?: getString(R.string.action_dismiss))
                .getView(recycled, parent)
    }

    fun interface Sender {
        fun send(message: RPCMessage)
    }

    companion object {
        private const val REPLY_REQUEST = 420
        @Volatile private var selectedNotification: NotificationData? = null
        @Volatile private var messageSink: Sender? = null

        @JvmStatic fun open(from: Activity, notification: NotificationData) {
            selectedNotification = notification
            from.startActivity(Intent(from, NotificationActionsActivity::class.java))
        }

        @JvmStatic fun setSender(sender: Sender?) {
            messageSink = sender
        }
    }
}
