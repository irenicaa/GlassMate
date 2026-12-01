package pro.irenica.glass.utility

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission

@SuppressLint("InlinedApi")
fun ComponentActivity.registerLocationPermissionRequest(
    finished: (granted: Boolean) -> Unit,
): ActivityResultLauncher<String> {
    val background = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) null else {
        registerForActivityResult(RequestPermission()) { allowed -> finished(allowed) }
    }
    return registerForActivityResult(RequestPermission()) { foregroundAllowed ->
        if (!foregroundAllowed) {
            finished(false)
        } else if (background == null) {
            finished(true)
        } else {
            background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
}
