package pro.irenica.glass.host.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.net.wifi.WifiManager
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import pro.irenica.glass.shared.media.sync.MediaDownloadReady
import pro.irenica.glass.shared.media.sync.MediaItemData
import pro.irenica.glass.shared.media.sync.MediaListResponse
import pro.irenica.glass.shared.media.sync.MediaOperationResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

class MediaSyncManager(context: Context) {
    private val appContext = context.applicationContext
    private val library = MediaLibrary()

    @Synchronized
    fun list(): MediaListResponse = runCatching {
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        )
        MediaListResponse(library.rebuild(roots).toTypedArray(), null)
    }.getOrElse { error ->
        Log.e(TAG, "Media scan failed", error)
        MediaListResponse(null, error.localizedMessage ?: "Media scan failed")
    }

    fun prepareDownload(id: String, listener: ReadyListener) {
        val media = synchronized(this) { library.find(id) }
        if (media == null) {
            listener.onReady(MediaDownloadReady(id, null, 0, null, "Media item not found"))
            return
        }
        thread(name = "GlassMateMediaServer") {
            runCatching {
                val address = glassWifiAddress()
                val server = OneShotMediaServer(address, media)
                listener.onReady(
                    MediaDownloadReady(id, server.url, media.length(), media.sha256(), null)
                )
                server.awaitRequest()
            }.onFailure { error ->
                Log.e(TAG, "Media download server failed", error)
                listener.onReady(
                    MediaDownloadReady(id, null, 0, null, error.localizedMessage ?: "Download failed")
                )
            }
        }
    }

    @Synchronized
    fun delete(id: String): MediaOperationResult {
        val target = library.find(id)
            ?: return MediaOperationResult(id, false, "Media item not found")
        if (!library.belongsToGallery(target)) {
            return MediaOperationResult(id, false, "Refusing to delete an unsafe path")
        }
        val removed = target.delete()
        if (removed) library.forget(id)
        return MediaOperationResult(id, removed, if (removed) "Deleted" else "Could not delete file")
    }

    @Suppress("DEPRECATION")
    private fun glassWifiAddress(): String {
        val manager = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val packed = manager.connectionInfo.ipAddress
        if (packed == 0) throw IOException("Glass is not connected to Wi-Fi")
        return List(4) { shift -> (packed shr (shift * 8)) and 0xff }.joinToString(".")
    }

    fun interface ReadyListener {
        fun onReady(ready: MediaDownloadReady)
    }

    private class MediaLibrary {
        private val filesById = linkedMapOf<String, File>()
        private var galleryRoots: List<File> = emptyList()

        fun rebuild(roots: List<File>): List<MediaItemData> {
            filesById.clear()
            galleryRoots = roots.mapNotNull { it.canonicalFileOrNull() }
            val result = mutableListOf<MediaItemData>()
            galleryRoots.forEach { collect(it, result) }
            return result.sortedByDescending(MediaItemData::modifiedAt)
        }

        fun find(id: String): File? = filesById[id]?.takeIf(File::isFile)
        fun forget(id: String) { filesById.remove(id) }

        fun belongsToGallery(file: File): Boolean {
            val candidate = file.canonicalFileOrNull() ?: return false
            return galleryRoots.any { root -> candidate.path.startsWith(root.path + File.separator) }
        }

        private fun collect(directory: File, output: MutableList<MediaItemData>) {
            directory.listFiles().orEmpty().forEach { candidate ->
                when {
                    candidate.isDirectory -> collect(candidate, output)
                    candidate.isFile -> describe(candidate)?.let { output += it }
                }
            }
        }

        private fun describe(file: File): MediaItemData? {
            val type = mediaType(file.name) ?: return null
            val canonical = file.canonicalFileOrNull() ?: return null
            val id = UUID.nameUUIDFromBytes(canonical.path.toByteArray(StandardCharsets.UTF_8)).toString()
            filesById[id] = canonical
            return MediaItemData(
                id,
                canonical.name,
                type,
                canonical.length(),
                canonical.lastModified(),
                PreviewFactory.create(canonical, type)
            )
        }
    }

    private class OneShotMediaServer(address: String, private val media: File) {
        private val token = UUID.randomUUID().toString()
        private val socket = ServerSocket(0, 1, InetAddress.getByName(address)).apply {
            soTimeout = 60_000
        }
        val url: String = "http://$address:${socket.localPort}/$token"

        fun awaitRequest() {
            socket.use { server -> server.accept().use(::respond) }
        }

        private fun respond(client: Socket) {
            client.soTimeout = 30_000
            val input = client.getInputStream()
            val request = readAsciiLine(input)
            if (request != "GET /$token HTTP/1.1") throw IOException("Unexpected media request")
            var start = 0L
            while (true) {
                val line = readAsciiLine(input)
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    start = line.substringAfter("bytes=", "0").substringBefore('-').trim().toLongOrNull() ?: 0L
                }
            }
            start = start.takeIf { it in 1 until media.length() } ?: 0L
            val remaining = media.length() - start
            val output = client.getOutputStream()
            val status = if (start == 0L) "HTTP/1.1 200 OK\r\n" else
                "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $start-${media.length() - 1}/${media.length()}\r\n"
            val headers = status +
                "Content-Type: ${mediaType(media.name)}\r\n" +
                "Content-Length: $remaining\r\nAccept-Ranges: bytes\r\nConnection: close\r\n\r\n"
            output.write(headers.toByteArray(StandardCharsets.US_ASCII))
            FileInputStream(media).use { source ->
                source.channel.position(start)
                source.copyTo(output, DEFAULT_BUFFER_SIZE)
            }
            output.flush()
        }

        private fun readAsciiLine(input: java.io.InputStream): String {
            val bytes = ByteArrayOutputStream()
            while (true) {
                val value = input.read()
                if (value == -1) throw IOException("Media request ended unexpectedly")
                if (value == '\n'.code) break
                if (value != '\r'.code) bytes.write(value)
                if (bytes.size() > 8192) throw IOException("Media request line is too long")
            }
            return bytes.toString(StandardCharsets.US_ASCII.name())
        }
    }

    private object PreviewFactory {
        fun create(file: File, type: String): ByteArray? = runCatching {
            val source = if (type.startsWith("video/")) videoFrame(file) else sampledImage(file)
            source?.useBitmap { bitmap ->
                val ratio = minOf(160f / bitmap.width, 100f / bitmap.height)
                val preview = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
                try {
                    ByteArrayOutputStream().use { bytes ->
                        preview.compress(Bitmap.CompressFormat.JPEG, 60, bytes)
                        bytes.toByteArray()
                    }
                } finally {
                    if (preview !== bitmap) preview.recycle()
                }
            }
        }.onFailure { Log.w(TAG, "Could not create preview for ${file.name}", it) }.getOrNull()

        @Suppress("DEPRECATION")
        private fun videoFrame(file: File): Bitmap? = ThumbnailUtils.createVideoThumbnail(
            file.absolutePath,
            MediaStore.Images.Thumbnails.MINI_KIND
        )

        private fun sampledImage(file: File): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val sample = (maxOf(bounds.outWidth, bounds.outHeight) / 320).coerceAtLeast(1)
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }

        private inline fun <T> Bitmap.useBitmap(block: (Bitmap) -> T): T = try {
            block(this)
        } finally {
            recycle()
        }
    }

    companion object {
        private const val TAG = "GlassMateMedia"

        private fun File.canonicalFileOrNull(): File? = runCatching { canonicalFile }.getOrNull()

        private fun mediaType(name: String): String? = when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "mp4" -> "video/mp4"
            "3gp" -> "video/3gpp"
            else -> null
        }

        private fun File.sha256(): String {
            val digest = MessageDigest.getInstance("SHA-256")
            inputStream().buffered().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }
        }
    }
}
