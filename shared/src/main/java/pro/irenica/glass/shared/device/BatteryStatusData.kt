package pro.irenica.glass.shared.device

import java.io.Serializable

data class BatteryStatusData(
    @JvmField val level: Int,
    @JvmField val isCharging: Boolean,
) : Serializable {
    val normalizedLevel: Int get() = level.coerceIn(0, 100)
}
