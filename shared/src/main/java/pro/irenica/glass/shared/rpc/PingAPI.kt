package pro.irenica.glass.shared.rpc

object PingAPI {
    const val ID: String = "Ping"
    const val PONG_ID: String = "Pong"

    fun isHeartbeat(service: String?): Boolean = service == ID || service == PONG_ID
}
