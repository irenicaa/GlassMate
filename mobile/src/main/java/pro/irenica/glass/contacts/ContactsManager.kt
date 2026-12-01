package pro.irenica.glass.contacts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import pro.irenica.glass.shared.contacts.ContactCommand
import pro.irenica.glass.shared.contacts.ContactData
import pro.irenica.glass.shared.contacts.ContactsAPI
import pro.irenica.glass.shared.contacts.ContactsUpdate
import pro.irenica.glass.shared.rpc.RPCMessage
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import pro.irenica.glass.R

class ContactsManager(context: Context, private val send: (RPCMessage) -> Unit) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("allowed_contacts", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val _contacts = MutableStateFlow(load())
    val contacts: StateFlow<List<ContactData>> = _contacts

    fun add(uri: Uri) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        appContext.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return
            val name = cursor.getString(0) ?: appContext.getString(R.string.unnamed_contact)
            val phone = cursor.getString(1) ?: return
            val updated = _contacts.value.filterNot { it.phone == phone } +
                    ContactData(UUID.randomUUID().toString(), name, phone)
            save(updated)
            publish()
        }
    }

    fun remove(id: String) {
        save(_contacts.value.filterNot { it.id == id })
        publish()
    }

    fun publish() = send(RPCMessage(ContactsAPI.ID, ContactsUpdate(_contacts.value.toTypedArray())))

    fun onCommand(command: ContactCommand) {
        val uri = Uri.parse(if (command.action == ContactCommand.Action.Call) "tel:${Uri.encode(command.phone)}" else "smsto:${Uri.encode(command.phone)}")
        val intent = if (command.action == ContactCommand.Action.Call) {
            Intent(Intent.ACTION_DIAL, uri)
        } else {
            Intent(Intent.ACTION_SENDTO, uri).putExtra("sms_body", "")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
    }

    private fun save(value: List<ContactData>) {
        _contacts.value = value
        prefs.edit().putString("items", gson.toJson(value.toTypedArray())).apply()
    }

    private fun load(): List<ContactData> = runCatching {
        gson.fromJson(prefs.getString("items", "[]"), Array<ContactData>::class.java).toList()
    }.getOrDefault(emptyList())
}
