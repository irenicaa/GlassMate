package pro.irenica.glass.shared.contacts

import java.io.Serializable

class ContactData(
    @JvmField val id: String,
    @JvmField val name: String,
    @JvmField val phone: String
) : Serializable

class ContactCommand(
    @JvmField val contactId: String,
    @JvmField val phone: String,
    @JvmField val action: Action
) : Serializable {
    enum class Action { Call, Sms }
}

class ContactsUpdate(contacts: Array<ContactData>?) : Serializable {
    @JvmField val contacts: Array<ContactData> = contacts ?: emptyArray()
}

object ContactsAPI { const val ID = "contacts" }
