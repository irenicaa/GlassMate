package pro.irenica.glass.apps

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import pro.irenica.glass.shared.apps.AppData
import pro.irenica.glass.shared.apps.AppInstallReady
import pro.irenica.glass.shared.apps.AppInstallRequest
import pro.irenica.glass.shared.apps.AppLaunchRequest
import pro.irenica.glass.shared.apps.AppListRequest
import pro.irenica.glass.shared.apps.AppListResponse
import pro.irenica.glass.shared.apps.AppOperationResult
import pro.irenica.glass.shared.apps.AppUninstallRequest
import pro.irenica.glass.shared.apps.AppsAPI
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.network.parseLocalTransferAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import pro.irenica.glass.R

data class AppsState(val apps: List<AppData> = emptyList(), val busy: Boolean = false, val status: String = "")

class AppsManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val send: (RPCMessage) -> Unit,
) {
    private val _state=MutableStateFlow(AppsState(status = text(R.string.apps_not_loaded)))
    val state: StateFlow<AppsState> = _state
    private var pending: PendingInstall? = null

    private data class PendingInstall(val requestId: String, val uri: Uri, val size: Long, val sha256: String)

    fun refresh(){ _state.value=_state.value.copy(busy=true,status=text(R.string.apps_loading)); send(RPCMessage(AppsAPI.ID,AppListRequest(System.currentTimeMillis()))) }
    fun launch(app:AppData){ _state.value=_state.value.copy(status=text(R.string.apps_launching, app.label)); send(RPCMessage(AppsAPI.ID,AppLaunchRequest(app.packageName))) }
    fun uninstall(app: AppData) {
        _state.value = _state.value.copy(busy = true, status = text(R.string.apps_requesting_uninstall, app.label))
        send(RPCMessage(AppsAPI.ID, AppUninstallRequest(app.packageName)))
    }

    fun install(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            try {
                val name = displayName(uri)
                require(name.endsWith(".apk", true)) { text(R.string.apps_error_not_apk) }
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(32 * 1024)
                    var size = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) { digest.update(buffer, 0, read); size += read }
                    }
                    size to digest.digest().joinToString("") { "%02x".format(it) }
                } ?: error(text(R.string.apps_error_open_apk))
                val id = UUID.randomUUID().toString()
                require(bytes.first in 1..MAX_APK_BYTES) { "APK слишком большой" }
                pending = PendingInstall(id, uri, bytes.first, bytes.second)
                Log.i(TAG, "Requesting APK installation: $name (${bytes.first} bytes)")
                _state.value = _state.value.copy(busy=true, status=text(R.string.apps_glass_preparing, name))
                send(RPCMessage(AppsAPI.ID, AppInstallRequest(id, name, bytes.first, bytes.second)))
            } catch (error: Exception) {
                Log.e(TAG, "Could not prepare APK installation", error)
                pending = null
                _state.value = _state.value.copy(busy=false, status=text(R.string.apps_apk_error, error.message.orEmpty()))
            }
        }
    }

    fun onMessage(payload:Any?){
        when(payload){
            is AppListResponse -> _state.value=if(payload.error==null) {
                if (pending == null) AppsState(payload.apps.toList(),false,text(R.string.apps_found, payload.apps.size))
                else _state.value.copy(apps = payload.apps.toList())
            } else AppsState(status=text(R.string.apps_error, payload.error.orEmpty()))
            is AppInstallReady -> onInstallReady(payload)
            is AppOperationResult -> {
                pending = null
                _state.value=_state.value.copy(
                    busy=false,
                    status = if (payload.success) payload.message else text(R.string.apps_error, payload.message),
                )
            }
        }
    }

    private fun onInstallReady(ready: AppInstallReady) {
        Log.i(TAG, "Glass APK upload readiness: success=${ready.success}")
        val transfer = pending
        if (transfer == null || transfer.requestId != ready.requestId) return
        if (!ready.success || ready.uploadUrl.isNullOrBlank()) {
            pending = null
            _state.value = _state.value.copy(busy=false, status=text(R.string.apps_glass_not_ready, ready.message))
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                _state.value = _state.value.copy(status=text(R.string.apps_sending_apk))
                val target = parseLocalTransferAddress(ready.uploadUrl)
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(target.host, target.port), 15_000)
                    socket.soTimeout = 120_000
                    val output = socket.getOutputStream()
                    val headers = buildString {
                        append("POST ${target.path} HTTP/1.1\r\n")
                        append("Host: ${target.host}:${target.port}\r\n")
                        append("Content-Type: application/vnd.android.package-archive\r\n")
                        append("Content-Length: ${transfer.size}\r\n")
                        append("X-Audio-Sha256: ${transfer.sha256}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(headers.toByteArray(Charsets.US_ASCII))
                    context.contentResolver.openInputStream(transfer.uri)!!.use { input -> input.copyTo(output, 32 * 1024) }
                    output.flush()
                    val status = socket.getInputStream().bufferedReader(Charsets.US_ASCII).readLine().orEmpty()
                    if (!status.startsWith("HTTP/1.1 2")) error("Glass отклонили APK")
                }
                _state.value = _state.value.copy(status=text(R.string.apps_confirm_install_on_glass))
            } catch (error: Exception) {
                Log.e(TAG, "APK transfer failed", error)
                pending = null
                _state.value = _state.value.copy(busy=false, status=text(R.string.apps_apk_transfer_error, error.message.orEmpty()))
            }
        }
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        return uri.lastPathSegment ?: "application.apk"
    }

    private fun text(id: Int, vararg args: Any): String = context.getString(id, *args)

    private companion object {
        const val TAG = "GlassMateApps"
        const val MAX_APK_BYTES = 100L * 1024L * 1024L
    }
}
