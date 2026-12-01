@file:Suppress("WrongConstant")

package pro.irenica.glass.host.notifications

import android.app.Activity
import android.media.AudioManager
import android.os.Bundle
import com.google.android.glass.media.Sounds
import com.google.android.glass.widget.CardScrollAdapter
import com.google.android.glass.widget.CardScrollView
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import pro.irenica.glass.platform.notifications.NotificationController
import pro.irenica.glass.shared.notifications.NotificationData
import pro.irenica.glass.shared.rpc.RPCMessage

class NotificationsActivity : Activity() {
    private val screenScope = CoroutineScope(Job() + Dispatchers.Main)
    private val items = mutableListOf<NotificationData>()
    private lateinit var cards: CardScrollView
    private lateinit var cardAdapter: NotificationCardAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cards = CardScrollView(this)
        cardAdapter = NotificationCardAdapter()
        cards.adapter = cardAdapter
        cards.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            items.getOrNull(position)?.let { notification ->
                (getSystemService(AUDIO_SERVICE) as? AudioManager)
                    ?.playSoundEffect(Sounds.TAP)
                NotificationActionsActivity.open(this, notification)
            }
        }
        setContentView(cards)

        screenScope.launch {
            NotificationController.instance.notifications.collectLatest { notifications ->
                items.clear()
                items += notifications
                    .filterNot { it.isOngoing }
                    .sortedByDescending { it.postedTime }
                if (items.isEmpty()) finish() else cardAdapter.notifyDataSetChanged()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        cards.activate()
    }

    override fun onPause() {
        cards.deactivate()
        super.onPause()
    }

    override fun onDestroy() {
        screenScope.cancel()
        super.onDestroy()
    }

    private inner class NotificationCardAdapter : CardScrollAdapter() {
        override fun getCount(): Int = items.size

        override fun getItem(position: Int): NotificationData = items[position]

        override fun getView(position: Int, recycled: View?, parent: ViewGroup?): View =
            NotificationViewBuilder.buildView(this@NotificationsActivity, items[position]).view

        override fun getPosition(item: Any?): Int =
            items.indexOf(item).takeIf { it >= 0 } ?: AdapterView.INVALID_POSITION
    }

    companion object {
        @Volatile var sender: ((RPCMessage) -> Unit)? = null
    }
}

fun NotificationController.getDismissibleNotifications(): List<NotificationData> =
    notifications.value.filterNot { it.isOngoing }
