package pro.irenica.glass.host

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import com.google.android.glass.widget.CardBuilder

class StartActivity : Activity() {
    private val handler = Handler()
    private val finishCard = Runnable { if (!isFinishing) finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startService(Intent(this, HostService::class.java))
        setContentView(
            CardBuilder(this, CardBuilder.Layout.TEXT)
                .setText(getString(R.string.glassmate_started))
                .setFootnote(getString(R.string.glassmate_waiting_for_phone))
                .getView()
        )
        handler.postDelayed(finishCard, CARD_TIMEOUT_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(finishCard)
        super.onDestroy()
    }

    companion object { private const val CARD_TIMEOUT_MS = 8_000L }
}
