package pro.irenica.glass.media

import android.content.Context
import android.os.Environment
import android.os.BatteryManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import pro.irenica.glass.R
import pro.irenica.glass.shared.media.sync.MediaDeleteRequest
import pro.irenica.glass.shared.media.sync.MediaDownloadReady
import pro.irenica.glass.shared.media.sync.MediaDownloadRequest
import pro.irenica.glass.shared.media.sync.MediaItemData
import pro.irenica.glass.shared.media.sync.MediaListRequest
import pro.irenica.glass.shared.media.sync.MediaListResponse
import pro.irenica.glass.shared.media.sync.MediaOperationResult
import pro.irenica.glass.shared.media.sync.MediaSyncAPI
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.network.parseLocalTransferAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

data class MediaSyncState(
    val items: List<MediaItemData> = emptyList(),
    val busy: Boolean = false,
    val status: String = "",
    val phoneUris: Map<String, String> = emptyMap(),
    val mode: MediaSyncMode = MediaSyncMode.Always,
)

enum class MediaSyncMode { Manual, Always, Wifi, WifiCharging }

class MediaSyncManager(
    context: Context,
    private val scope: CoroutineScope,
    private val send: (RPCMessage) -> Unit,
) {
    private val appContext = context.applicationContext
    private val phoneMedia = PhoneMediaStore(appContext)
    private val _state = MutableStateFlow(MediaSyncState())
    val state: StateFlow<MediaSyncState> = _state
    private val pendingDownloads = mutableMapOf<String, CompletableDeferred<MediaDownloadReady>>()
    private val pendingDeletes = mutableMapOf<String, CompletableDeferred<MediaOperationResult>>()
    private val preferences = appContext.getSharedPreferences("media_sync", Context.MODE_PRIVATE)
    private val autoQueue = ArrayDeque<MediaItemData>()

    init {
        val saved = preferences.getString("mode", MediaSyncMode.Always.name)
        _state.value = _state.value.copy(
            mode = MediaSyncMode.entries.firstOrNull { it.name == saved } ?: MediaSyncMode.Always,
            status = text(R.string.media_not_loaded),
        )
    }

    fun setMode(mode: MediaSyncMode) {
        preferences.edit().putString("mode", mode.name).apply()
        _state.value = _state.value.copy(mode = mode, status = text(R.string.media_sync_mode_changed))
        if (mode != MediaSyncMode.Manual) refresh()
    }

    fun refresh() {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, status = text(R.string.media_loading_list))
        send(RPCMessage(MediaSyncAPI.ID, MediaListRequest(System.currentTimeMillis())))
    }

    fun refreshIfAutomatic() {
        if (_state.value.mode != MediaSyncMode.Manual) refresh()
    }

    fun import(item: MediaItemData) {
        if (_state.value.busy) return
        scope.launch {
            _state.value = _state.value.copy(busy = true, status = text(R.string.media_preparing_file, item.name))
            try {
                val deferred = CompletableDeferred<MediaDownloadReady>()
                synchronized(pendingDownloads) { pendingDownloads[item.id] = deferred }
                send(RPCMessage(MediaSyncAPI.ID, MediaDownloadRequest(item.id)))
                val ready = withTimeout(60_000L) { deferred.await() }
                if (ready.error != null || ready.url == null) error(ready.error ?: "Glass не выдал файл")
                val target = withContext(Dispatchers.IO) { download(item, ready) }
                val phoneUri = phoneMedia.publish(target, item)
                _state.value = _state.value.copy(
                    busy = false,
                    status = text(R.string.media_imported, item.name),
                    phoneUris = _state.value.phoneUris + (item.id to phoneUri.toString()),
                )
            } catch (error: Throwable) {
                _state.value = _state.value.copy(busy = false, status = text(R.string.media_import_error, error.message.orEmpty()))
            } finally {
                synchronized(pendingDownloads) { pendingDownloads.remove(item.id) }
                importNextAutomatically()
            }
        }
    }

    fun delete(items: List<MediaItemData>, target: MediaDeleteTarget) {
        if (_state.value.busy || items.isEmpty()) return
        scope.launch {
            _state.value = _state.value.copy(busy = true)
            val summary = MediaBatchDeleteRunner().run(
                items = items.distinctBy(MediaItemData::id),
                target = target,
                onProgress = { completed, total, item ->
                    _state.value = _state.value.copy(
                        status = text(R.string.media_delete_progress, completed, total, item.name)
                    )
                },
                deleteGlass = ::deleteFromGlassAndAwait,
                deletePhone = ::deleteFromPhoneNow,
            )
            _state.value = _state.value.copy(
                busy = false,
                status = if (summary.successful) {
                    text(R.string.media_delete_complete, summary.requested)
                } else {
                    text(R.string.media_delete_partial, summary.failures.size, summary.requested)
                },
            )
            if (target != MediaDeleteTarget.Phone && summary.glassDeleted > 0) refresh()
        }
    }

    fun onMessage(payload: Any?) {
        when (payload) {
            is MediaListResponse -> {
                _state.value = if (payload.error == null) {
                    _state.value.copy(
                        items = payload.items.toList(),
                        busy = false,
                        status = text(R.string.media_files_on_glass, payload.items.size),
                    )
                } else {
                    _state.value.copy(busy = false, status = text(R.string.media_list_error, payload.error.orEmpty()))
                }
                if (payload.error == null) {
                    resolvePhoneCopies(payload.items.toList())
                }
            }
            is MediaDownloadReady -> synchronized(pendingDownloads) {
                pendingDownloads[payload.id]?.complete(payload)
            }
            is MediaOperationResult -> synchronized(pendingDeletes) {
                pendingDeletes.remove(payload.id)?.complete(payload)
            }
        }
    }

    private fun prepareAutomaticImport(items: List<MediaItemData>) {
        val mode = _state.value.mode
        if (mode == MediaSyncMode.Manual || !automaticConditionsMet(mode)) return
        autoQueue.clear()
        items.filterNot { it.id in _state.value.phoneUris }.forEach(autoQueue::addLast)
        importNextAutomatically()
    }

    private suspend fun deleteFromGlassAndAwait(item: MediaItemData): MediaDeleteAttempt {
        val deferred = CompletableDeferred<MediaOperationResult>()
        synchronized(pendingDeletes) { pendingDeletes[item.id] = deferred }
        return try {
            send(RPCMessage(MediaSyncAPI.ID, MediaDeleteRequest(item.id)))
            val result = withTimeout(DELETE_TIMEOUT_MS) { deferred.await() }
            MediaDeleteAttempt(result.success, result.message)
        } catch (error: Throwable) {
            MediaDeleteAttempt(false, error.message)
        } finally {
            synchronized(pendingDeletes) { pendingDeletes.remove(item.id) }
        }
    }

    private suspend fun deleteFromPhoneNow(item: MediaItemData): MediaDeleteAttempt = withContext(Dispatchers.IO) {
        val result = phoneMedia.delete(item, _state.value.phoneUris[item.id])
        if (!result.success) return@withContext result
        _state.value = _state.value.copy(
            phoneUris = _state.value.phoneUris - item.id,
        )
        result
    }

    private fun importNextAutomatically() {
        if (_state.value.busy || autoQueue.isEmpty()) return
        val mode = _state.value.mode
        if (!automaticConditionsMet(mode)) {
            autoQueue.clear()
            _state.value = _state.value.copy(status = text(R.string.media_sync_waiting_conditions))
            return
        }
        import(autoQueue.removeFirst())
    }

    private fun automaticConditionsMet(mode: MediaSyncMode): Boolean {
        if (mode == MediaSyncMode.Manual) return false
        if (mode == MediaSyncMode.Always) return true
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivity.activeNetwork ?: return false
        val wifi = connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        if (!wifi) return false
        if (mode == MediaSyncMode.Wifi) return true
        val battery = appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return battery.isCharging
    }

    private fun download(item: MediaItemData, ready: MediaDownloadReady): File {
        require(ready.size in 1..MAX_MEDIA_BYTES) { text(R.string.media_error_invalid_size) }
        require(ready.sha256?.matches(Regex("[a-fA-F0-9]{64}")) == true) { text(R.string.media_error_invalid_checksum) }
        val address = parseLocalTransferAddress(ready.url!!)
        val directory = appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?.resolve("GlassMate") ?: File(appContext.filesDir, "imported_media")
        directory.mkdirs()
        val safeName = item.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val target = File(directory, safeName)
        var offset = if (target.isFile && target.length() < ready.size) target.length() else 0L
        if (target.length() > ready.size) target.delete()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(address.host, address.port), 15_000)
            socket.soTimeout = 60_000
            val request = buildString {
                append("GET ${address.path} HTTP/1.1\r\n")
                append("Host: ${address.host}:${address.port}\r\n")
                if (offset > 0) append("Range: bytes=$offset-\r\n")
                append("Connection: close\r\n\r\n")
            }
            socket.getOutputStream().apply { write(request.toByteArray(Charsets.US_ASCII)); flush() }
            val input = BufferedInputStream(socket.getInputStream(), 32 * 1024)
            val status = readAsciiLine(input)
            val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: error(text(R.string.media_error_invalid_response))
            if (code !in 200..299) error("Glass download HTTP $code")
            var contentLength: Long? = null
            while (true) {
                val line = readAsciiLine(input)
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(':').trim().toLongOrNull()
                }
            }
            if (offset > 0 && code != 206) {
                offset = 0
                target.delete()
            }
            val expected = ready.size - offset
            require(contentLength == expected) { "Glass прислал неверный размер файла" }
            FileOutputStream(target, offset > 0).use { output ->
                val buffer = ByteArray(32 * 1024)
                var remaining = expected
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) throw IOException(text(R.string.media_error_transfer_interrupted))
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
        }
        if (target.length() != ready.size) error(text(R.string.media_error_incomplete_file, target.length(), ready.size))
        if (!sha256(target).equals(ready.sha256, ignoreCase = true)) {
            target.delete()
            error(text(R.string.media_error_checksum_mismatch))
        }
        return target
    }

    private fun resolvePhoneCopies(items: List<MediaItemData>) {
        scope.launch {
            val uris = phoneMedia.resolve(items)
            _state.value = _state.value.copy(phoneUris = uris)
            prepareAutomaticImport(items)
        }
    }

    private fun text(id: Int, vararg args: Any): String = appContext.getString(id, *args)

    private fun readAsciiLine(input: BufferedInputStream): String {
        val bytes = ArrayList<Byte>()
        while (bytes.size <= MAX_HEADER_LINE_BYTES) {
            val value = input.read()
            if (value < 0) throw IOException(text(R.string.media_error_response_interrupted))
            if (value == '\n'.code) {
                if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.removeAt(bytes.lastIndex)
                return bytes.toByteArray().toString(Charsets.US_ASCII)
            }
            bytes.add(value.toByte())
        }
        throw IOException(text(R.string.media_error_header_too_long))
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_MEDIA_BYTES = 2L * 1024L * 1024L * 1024L
        const val MAX_HEADER_LINE_BYTES = 8 * 1024
        const val DELETE_TIMEOUT_MS = 30_000L
    }
}
