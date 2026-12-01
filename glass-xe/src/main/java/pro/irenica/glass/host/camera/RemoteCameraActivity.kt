package pro.irenica.glass.host.camera

import android.app.Activity
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceCommandResult
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RemoteCameraActivity : Activity() {
    private var output: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val destination = createDestination() ?: run {
            report(false, getString(R.string.camera_storage_error))
            return
        }
        output = destination
        val capture = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(
            MediaStore.EXTRA_OUTPUT,
            Uri.fromFile(destination)
        )
        runCatching { startActivityForResult(capture, CAPTURE_REQUEST) }
            .onFailure { report(false, it.localizedMessage ?: getString(R.string.msg_camera_unavailable)) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CAPTURE_REQUEST) return
        val photo = output
        val captured = resultCode == RESULT_OK && photo?.let { it.isFile && it.length() > 0L } == true
        if (captured) {
            MediaScannerConnection.scanFile(
                this,
                arrayOf(photo!!.absolutePath),
                arrayOf("image/jpeg"),
                null
            )
        } else {
            photo?.takeIf(File::exists)?.delete()
        }
        report(
            captured,
            if (captured) photo!!.name else getString(R.string.camera_capture_cancelled)
        )
    }

    private fun createDestination(): File? {
        val gallery = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            "GlassMate"
        )
        if (!gallery.isDirectory && !gallery.mkdirs()) return null
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return File(gallery, "glassmate-$timestamp.jpg")
    }

    private fun report(success: Boolean, detail: String) {
        resultSink?.send(DeviceCommandResult(DeviceCommand.Action.TakePhoto, success, detail))
        finish()
    }

    fun interface ResultSender {
        fun send(result: DeviceCommandResult)
    }

    companion object {
        private const val CAPTURE_REQUEST = 421
        @Volatile private var resultSink: ResultSender? = null

        @JvmStatic fun setSender(sender: ResultSender?) {
            resultSink = sender
        }
    }
}
