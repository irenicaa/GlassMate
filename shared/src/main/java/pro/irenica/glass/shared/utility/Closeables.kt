package pro.irenica.glass.shared.utility

import java.io.Closeable

object Closeables {
    @JvmStatic
    fun close(resource: Closeable?) {
        runCatching { resource?.close() }
    }
}
