package pro.irenica.glass.core

data class ConnectionDiagnostics(
    val transport: Settings.HostMode,
    val state: ConnectionState = ConnectionState.Waiting,
    val remote: String? = null,
    val lastMessageAt: Long? = null,
    val lastError: String? = null,
    val lastConnectedAt: Long? = null,
    val lastLatitude: Double? = null,
    val lastLongitude: Double? = null,
    val savedRemote: String? = null,
)

enum class ConnectionState {
    Waiting,
    TransportConnected,
    GlassReady,
    Disconnected,
    Stopped,
}
