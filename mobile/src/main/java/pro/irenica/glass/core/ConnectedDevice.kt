package pro.irenica.glass.core

import pro.irenica.glass.shared.device.BatteryStatusData
import pro.irenica.glass.shared.device.DeviceHello
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds information about connected device.
 * Exposed as a flow from [GlassService].
 * If null, no device is connected.
 */
data class ConnectedDevice(
    val name: StateFlow<String>,
    val batteryStatus: StateFlow<BatteryStatusData?>, // null if not available yet
    val hello: StateFlow<DeviceHello?>,
    val handshakeState: StateFlow<HandshakeState>,
)

enum class HandshakeState {
    Waiting,
    Ready,
    Incompatible,
    TimedOut,
}
