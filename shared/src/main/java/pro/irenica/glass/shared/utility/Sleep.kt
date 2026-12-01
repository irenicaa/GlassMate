package pro.irenica.glass.shared.utility

object Sleep {
    @JvmStatic
    fun sleep(durationMs: Long) {
        if (durationMs <= 0) return
        try {
            Thread.sleep(durationMs)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
