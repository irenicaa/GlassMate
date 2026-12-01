package pro.irenica.glass.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import pro.irenica.glass.R
import pro.irenica.glass.shared.media.sync.MediaItemData
import java.io.File

internal class PhoneMediaStore(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun publish(source: File, item: MediaItemData): Uri = withContext(Dispatchers.IO) {
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) publishScoped(source, item)
            else publishLegacy(source, item)
        preferences.edit().putString(uriKey(item.id), uri.toString()).apply()
        uri
    }

    suspend fun delete(item: MediaItemData, knownUri: String?): MediaDeleteAttempt = withContext(Dispatchers.IO) {
        val uri = knownUri?.let(Uri::parse) ?: find(item)
            ?: return@withContext MediaDeleteAttempt(true)
        val removed = runCatching { resolver.delete(uri, null, null) > 0 }
            .getOrElse { return@withContext MediaDeleteAttempt(false, it.message) }
        if (!removed) return@withContext MediaDeleteAttempt(false, appContext.getString(R.string.media_delete_phone_error, item.name))
        preferences.edit().remove(uriKey(item.id)).apply()
        MediaDeleteAttempt(true)
    }

    suspend fun resolve(items: List<MediaItemData>): Map<String, String> = withContext(Dispatchers.IO) {
        items.mapNotNull { item -> find(item)?.let { item.id to it.toString() } }.toMap().also { found ->
            preferences.edit().apply {
                items.forEach { item ->
                    found[item.id]?.let { putString(uriKey(item.id), it) } ?: remove(uriKey(item.id))
                }
            }.apply()
        }
    }

    private fun publishScoped(source: File, item: MediaItemData): Uri {
        val collection = collection(item)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(item))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: error(appContext.getString(R.string.media_error_create_phone_file))
        try {
            resolver.openOutputStream(uri, "w")!!.use { output -> source.inputStream().use { it.copyTo(output, BUFFER_SIZE) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            source.delete()
            return uri
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun publishLegacy(source: File, item: MediaItemData): Uri {
        val root = Environment.getExternalStoragePublicDirectory(
            if (item.mimeType.startsWith("video/")) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        )
        val directory = File(root, "GlassMate").apply { mkdirs() }
        val target = File(directory, item.name.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        source.copyTo(target, overwrite = true, bufferSize = BUFFER_SIZE)
        source.delete()
        val scanned = CompletableDeferred<Uri?>()
        MediaScannerConnection.scanFile(appContext, arrayOf(target.path), arrayOf(item.mimeType)) { _, uri ->
            scanned.complete(uri)
        }
        return withTimeout(SCAN_TIMEOUT_MS) { scanned.await() }
            ?: Uri.fromFile(target)
    }

    private fun find(item: MediaItemData): Uri? {
        preferences.getString(uriKey(item.id), null)?.let { saved ->
            Uri.parse(saved).takeIf(::exists)?.let { return it }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = collection(item)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND " +
            "${MediaStore.MediaColumns.SIZE}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
        return resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            selection,
            arrayOf(item.name, item.size.toString(), relativePath(item)),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            if (cursor.moveToFirst()) Uri.withAppendedPath(collection, cursor.getLong(0).toString()) else null
        }
    }

    private fun exists(uri: Uri): Boolean = runCatching {
        resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)

    private fun collection(item: MediaItemData): Uri = if (item.mimeType.startsWith("video/"))
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    private fun relativePath(item: MediaItemData): String =
        if (item.mimeType.startsWith("video/")) "Movies/GlassMate/" else "Pictures/GlassMate/"

    private fun uriKey(id: String) = "phone_uri_$id"

    private companion object {
        const val PREFS_NAME = "media_sync_files"
        const val BUFFER_SIZE = 32 * 1024
        const val SCAN_TIMEOUT_MS = 15_000L
    }
}
