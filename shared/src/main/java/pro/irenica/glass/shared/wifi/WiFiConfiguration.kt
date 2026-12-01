package pro.irenica.glass.shared.wifi

import java.io.Serializable

class WiFiConfiguration() : Serializable {
    @JvmField var ssid: String? = null
    @JvmField var password: String? = null

    constructor(networkName: String, networkPassword: String) : this() {
        ssid = networkName
        password = networkPassword
    }

    fun isComplete(): Boolean = !ssid.isNullOrBlank() && password != null
}
