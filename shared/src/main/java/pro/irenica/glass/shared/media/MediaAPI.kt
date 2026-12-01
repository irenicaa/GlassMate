package pro.irenica.glass.shared.media

object MediaAPI {
    const val ID: String = "Media"

    fun accepts(service: String?): Boolean = service.equals(ID, ignoreCase = true)
}

