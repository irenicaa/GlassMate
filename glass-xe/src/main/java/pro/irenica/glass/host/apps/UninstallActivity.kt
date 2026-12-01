package pro.irenica.glass.host.apps

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import pro.irenica.glass.shared.apps.AppOperationResult

class UninstallActivity : Activity() {
    private var targetPackage = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetPackage = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        if (targetPackage.isBlank()) {
            complete(false, "Missing package name")
            return
        }
        pendingRequest().edit()
            .putString(PENDING_PACKAGE, targetPackage)
            .putLong(PENDING_SINCE, System.currentTimeMillis())
            .apply()
        runCatching {
            startActivityForResult(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:$targetPackage")),
                REMOVE_REQUEST
            )
        }.onFailure { complete(false, it.localizedMessage.orEmpty()) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REMOVE_REQUEST) return
        val removed = try {
            packageManager.getApplicationInfo(targetPackage, 0)
            false
        } catch (_: PackageManager.NameNotFoundException) {
            true
        }
        complete(removed, if (removed) "Application removed" else "Removal cancelled")
    }

    private fun complete(success: Boolean, detail: String) {
        pendingRequest().edit().clear().apply()
        resultSink?.send(AppOperationResult(targetPackage, success, detail))
        finish()
    }

    private fun pendingRequest() = getSharedPreferences(PREFERENCES, MODE_PRIVATE)

    fun interface ResultSender { fun send(result: AppOperationResult) }

    companion object {
        const val PREFERENCES = "glassmate_uninstall"
        const val PENDING_PACKAGE = "pending_package"
        const val PENDING_SINCE = "pending_since"
        private const val EXTRA_PACKAGE = "package_name"
        private const val REMOVE_REQUEST = 422
        @Volatile private var resultSink: ResultSender? = null

        @JvmStatic fun setSender(sender: ResultSender?) { resultSink = sender }
        @JvmStatic fun start(context: Context, packageName: String) {
            context.startActivity(Intent(context, UninstallActivity::class.java).apply {
                putExtra(EXTRA_PACKAGE, packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}
