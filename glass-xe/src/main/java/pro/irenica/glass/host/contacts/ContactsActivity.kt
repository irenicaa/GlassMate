package pro.irenica.glass.host.contacts

import android.app.Activity
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector
import com.google.android.glass.widget.CardBuilder
import com.google.android.glass.widget.CardScrollAdapter
import com.google.android.glass.widget.CardScrollView
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.contacts.ContactCommand
import pro.irenica.glass.shared.contacts.ContactData
import pro.irenica.glass.shared.contacts.ContactsAPI
import pro.irenica.glass.shared.rpc.RPCMessage

class ContactsActivity : Activity() {
    private lateinit var cards: CardScrollView
    private lateinit var gestures: GestureDetector
    private val visibleContacts by lazy { contactSnapshot() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cards = CardScrollView(this).apply { adapter = ContactCards(visibleContacts) }
        gestures = GestureDetector(this).setBaseListener(::handleGesture)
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

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        gestures.onMotionEvent(event) || super.onGenericMotionEvent(event)

    private fun handleGesture(gesture: Gesture): Boolean {
        val contact = visibleContacts.getOrNull(cards.selectedItemPosition) ?: return false
        val action = when (gesture) {
            Gesture.TAP -> ContactCommand.Action.Call
            Gesture.TWO_TAP -> ContactCommand.Action.Sms
            else -> return false
        }
        messageSink?.send(
            RPCMessage(ContactsAPI.ID, ContactCommand(contact.id, contact.phone, action))
        )
        return true
    }

    private inner class ContactCards(private val items: List<ContactData>) : CardScrollAdapter() {
        override fun getCount(): Int = items.size.coerceAtLeast(1)
        override fun getItem(position: Int): Any? = items.getOrNull(position)
        override fun getPosition(item: Any?): Int = items.indexOf(item).coerceAtLeast(0)

        override fun getView(position: Int, recycled: View?, parent: ViewGroup?): View {
            val contact = items.getOrNull(position)
            val builder = CardBuilder(this@ContactsActivity, CardBuilder.Layout.TEXT)
            if (contact == null) {
                builder.setText(getString(R.string.contacts_empty))
            } else {
                builder.setText(contact.name)
                    .setFootnote(getString(R.string.contacts_action_hint, contact.phone))
            }
            return builder.getView(recycled, parent)
        }
    }

    fun interface Sender {
        fun send(message: RPCMessage)
    }

    companion object {
        @Volatile private var contacts: List<ContactData> = emptyList()
        @Volatile private var messageSink: Sender? = null

        @JvmStatic fun update(value: Array<ContactData>?) {
            contacts = value?.toList().orEmpty()
        }

        @JvmStatic fun setSender(sender: Sender?) {
            messageSink = sender
        }

        private fun contactSnapshot(): List<ContactData> = contacts.toList()
    }
}
