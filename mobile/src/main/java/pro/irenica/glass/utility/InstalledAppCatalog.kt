package pro.irenica.glass.utility

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.collection.LruCache

class InstalledAppCatalog(context: Context, cacheSize: Int = 64) {
    private val packages = context.applicationContext.packageManager
    private val entries = LruCache<String, Entry>(cacheSize)

    data class Entry(val displayName: String, val icon: Drawable?)

    fun find(packageId: String): Entry {
        entries[packageId]?.let { return it }
        val resolved = runCatching {
            val application = packages.getApplicationInfo(packageId, 0)
            Entry(
                displayName = packages.getApplicationLabel(application).toString(),
                icon = packages.getApplicationIcon(application),
            )
        }.getOrElse { Entry(displayName = packageId, icon = null) }
        entries.put(packageId, resolved)
        return resolved
    }
}
