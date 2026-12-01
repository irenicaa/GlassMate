package pro.irenica.glass.host

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem

class BroadcastingStopMenuActivity : Activity() {
    private var completion: Intent? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        @Suppress("DEPRECATION")
        completion = intent.getParcelableExtra(EXTRA_COMPLETION)
        if (completion == null) finish()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); openOptionsMenu() }
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.notification_card, menu)
        return true
    }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.action_dismiss) return super.onOptionsItemSelected(item)
        completion?.let(::sendBroadcast)
        finish()
        return true
    }
    override fun onOptionsMenuClosed(menu: Menu) { super.onOptionsMenuClosed(menu); finish() }

    companion object {
        private const val EXTRA_COMPLETION = "pro.irenica.glass.extra.COMPLETION"
        @JvmStatic fun createIntent(context: Context, completion: Intent): PendingIntent =
            PendingIntent.getActivity(context, completion.hashCode(),
                Intent(context, BroadcastingStopMenuActivity::class.java).putExtra(EXTRA_COMPLETION, completion), 0)
    }
}
