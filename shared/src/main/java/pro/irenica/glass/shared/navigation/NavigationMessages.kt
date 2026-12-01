package pro.irenica.glass.shared.navigation

import java.io.Serializable

class NavigationTarget(
    @JvmField val latitude: Double,
    @JvmField val longitude: Double,
    @JvmField val label: String
) : Serializable

class NavigationStep @JvmOverloads constructor(
    @JvmField val instruction: String,
    @JvmField val road: String,
    @JvmField val distanceMeters: Double,
    @JvmField val durationSeconds: Double,
    @JvmField val maneuverType: String = "continue",
    @JvmField val maneuverModifier: String = "",
    @JvmField val maneuverLatitude: Double = 0.0,
    @JvmField val maneuverLongitude: Double = 0.0
) : Serializable

class NavigationRoute(
    @JvmField val target: NavigationTarget,
    steps: Array<NavigationStep>?,
    @JvmField val distanceMeters: Double,
    @JvmField val durationSeconds: Double,
    @JvmField val createdAt: Long
) : Serializable {
    @JvmField val steps: Array<NavigationStep> = steps ?: emptyArray()
}

object NavigationAPI { const val ID = "navigation" }
