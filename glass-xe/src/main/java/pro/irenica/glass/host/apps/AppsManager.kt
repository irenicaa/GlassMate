package pro.irenica.glass.host.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.util.Log
import pro.irenica.glass.host.audio.HttpUploadHeaders
import pro.irenica.glass.shared.apps.AppData
import pro.irenica.glass.shared.apps.AppInstallRequest
import pro.irenica.glass.shared.apps.AppListResponse
import pro.irenica.glass.shared.apps.AppOperationResult
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

class AppsManager(context: Context) {
    private val appContext = context.applicationContext
    private val packages = appContext.packageManager

    fun list(): AppListResponse = runCatching {
        val apps = packages.getInstalledPackages(0).mapNotNull { info ->
            val application = info.applicationInfo ?: return@mapNotNull null
            findLaunchIntent(info.packageName) ?: return@mapNotNull null
            @Suppress("DEPRECATION")
            AppData(
                info.packageName,
                packages.getApplicationLabel(application).toString(),
                info.versionName.orEmpty(),
                info.versionCode.toLong(),
                true,
                application.flags and ApplicationInfo.FLAG_SYSTEM != 0
            )
        }.sortedBy { it.label.lowercase(Locale.getDefault()) }
        AppListResponse(apps.toTypedArray(), null)
    }.getOrElse { AppListResponse(null, it.localizedMessage) }

    fun launch(packageName: String): AppOperationResult {
        val intent = findLaunchIntent(packageName)
            ?: return AppOperationResult(packageName, false, "Application is not launchable")
        return runCatching {
            appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            AppOperationResult(packageName, true, "Launched")
        }.getOrElse { AppOperationResult(packageName, false, it.localizedMessage) }
    }

    fun uninstall(packageName: String): AppOperationResult {
        if (packageName == appContext.packageName) {
            return AppOperationResult(packageName, false, "GlassMate cannot remove itself")
        }
        return runCatching {
            val application = packages.getApplicationInfo(packageName, 0)
            if (application.flags and ApplicationInfo.FLAG_SYSTEM != 0) {
                AppOperationResult(packageName, false, "System applications cannot be removed")
            } else {
                UninstallActivity.start(appContext, packageName)
                AppOperationResult(packageName, true, "Confirm removal on Glass")
            }
        }.getOrElse { AppOperationResult(packageName, false, it.localizedMessage) }
    }

    fun prepareInstall(request: AppInstallRequest, listener: InstallListener) {
        runCatching {
            require(request.size in 1..MAX_APK_BYTES) { "Invalid APK size" }
            require(CHECKSUM.matches(request.sha256)) { "Invalid APK checksum" }
            val address = wifiAddress()
            val session = ApkUploadSession(address, request, listener)
            listener.onReady(request.requestId, true, session.url, "Ready")
            thread(name = "GlassMateApkUpload") { session.receive() }
        }.onFailure { listener.onReady(request.requestId, false, null, it.localizedMessage) }
    }

    private fun findLaunchIntent(packageName: String): Intent? {
        packages.getLaunchIntentForPackage(packageName)?.let { return it }
        val voice = Intent(GLASS_VOICE_TRIGGER)
        val activity = packages.queryIntentActivities(voice, 0)
            .firstOrNull { it.activityInfo?.packageName == packageName }
            ?.activityInfo ?: return null
        return Intent(GLASS_VOICE_TRIGGER).setClassName(packageName, activity.name)
    }

    @Suppress("DEPRECATION")
    private fun wifiAddress(): String {
        val packed = (appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .connectionInfo.ipAddress
        if (packed == 0) throw IOException("Glass is not connected to Wi-Fi")
        return List(4) { (packed shr (it * 8)) and 0xff }.joinToString(".")
    }

    private inner class ApkUploadSession(
        address: String,
        private val request: AppInstallRequest,
        private val listener: InstallListener
    ) {
        private val token = UUID.randomUUID().toString()
        private val server = ServerSocket(0, 1, InetAddress.getByName(address)).apply { soTimeout = 120_000 }
        val url = "http://$address:${server.localPort}/$token"
        private val destination = File(appContext.cacheDir, "install-${safeId(request.requestId)}.apk")

        fun receive() {
            runCatching {
                server.use { it.accept().use(::readUpload) }
                installVerifiedApk()
                listener.onResult(AppOperationResult(request.requestId, true, "APK verified; confirm installation on Glass"))
            }.onFailure { error ->
                destination.delete()
                Log.e(TAG, "APK upload failed", error)
                listener.onResult(AppOperationResult(request.requestId, false, error.localizedMessage))
            }
        }

        private fun readUpload(socket: Socket) {
            socket.soTimeout = 60_000
            val input = socket.getInputStream()
            val header = HttpUploadHeaders.read(input)
            if (header.requestLine != "POST /$token HTTP/1.1") throw IOException("Unexpected upload request")
            if (header.contentLength != request.size) throw IOException("APK size mismatch")
            FileOutputStream(destination, false).use { output ->
                var remaining = request.size
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) throw IOException("Upload ended early")
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            if (!destination.sha256().equals(request.sha256, ignoreCase = true)) throw IOException("APK checksum mismatch")
            socket.getOutputStream().apply {
                write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                flush()
            }
        }

        private fun installVerifiedApk() {
            if (!destination.setReadable(true, false)) {
                throw IOException("Could not expose the verified APK to the system installer")
            }
            appContext.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(destination), APK_MIME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    interface InstallListener {
        fun onReady(requestId: String, success: Boolean, uploadUrl: String?, message: String?)
        fun onResult(result: AppOperationResult)
    }

    companion object {
        private const val TAG = "GlassMateApps"
        private const val MAX_APK_BYTES = 100L * 1024L * 1024L
        private const val GLASS_VOICE_TRIGGER = "com.google.android.glass.action.VOICE_TRIGGER"
        private const val APK_MIME = "application/vnd.android.package-archive"
        private val CHECKSUM = Regex("[a-fA-F0-9]{64}")
        private fun safeId(value: String) = value.filter { it.isLetterOrDigit() || it == '-' }.ifBlank { "upload" }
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
            return digest.digest().joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }
        }
    }
}
