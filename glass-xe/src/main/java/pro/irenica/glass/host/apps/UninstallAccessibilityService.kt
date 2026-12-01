package pro.irenica.glass.host.apps

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class UninstallAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val confirm = Runnable { confirmCurrentRequest() }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != PACKAGE_INSTALLER) return
        handler.removeCallbacks(confirm)
        handler.postDelayed(confirm, UI_SETTLE_MS)
    }

    override fun onInterrupt() = handler.removeCallbacks(confirm)

    private fun confirmCurrentRequest() {
        val preferences = getSharedPreferences(UninstallActivity.PREFERENCES, MODE_PRIVATE)
        val packageName = preferences.getString(UninstallActivity.PENDING_PACKAGE, null)
        val requestedAt = preferences.getLong(UninstallActivity.PENDING_SINCE, 0L)
        if (packageName.isNullOrBlank() || System.currentTimeMillis() - requestedAt > REQUEST_LIFETIME_MS) {
            preferences.edit().clear().apply()
            return
        }
        rootInActiveWindow
            ?.findAccessibilityNodeInfosByViewId(CONFIRM_BUTTON)
            .orEmpty()
            .firstOrNull { it.isEnabled && it.isClickable }
            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    companion object {
        private const val PACKAGE_INSTALLER = "com.android.packageinstaller"
        private const val CONFIRM_BUTTON = "com.android.packageinstaller:id/ok_button"
        private const val UI_SETTLE_MS = 150L
        private const val REQUEST_LIFETIME_MS = 30_000L
    }
}
