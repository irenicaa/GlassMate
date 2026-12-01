package pro.irenica.glass.shared.gps

import java.io.Serializable

class Location : Serializable {
    @JvmField var latitude: Double = 0.0
    @JvmField var longitude: Double = 0.0
    @JvmField var altitude: Double = 0.0
    @JvmField var speed: Float = 0f
    @JvmField var bearing: Float = 0f
    @JvmField var accuracy: Float = 0f

    fun hasValidCoordinates(): Boolean = latitude in -90.0..90.0 && longitude in -180.0..180.0
}
