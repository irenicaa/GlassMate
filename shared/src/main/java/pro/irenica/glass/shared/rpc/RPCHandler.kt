package pro.irenica.glass.shared.rpc

import android.os.Handler
import android.os.Looper

class RPCHandler @JvmOverloads constructor(
    private val target: RPCMessageListener,
    looper: Looper = Looper.getMainLooper(),
) : RPCMessageListener {
    private val mainThread = Handler(looper)

    private fun deliver(block: RPCMessageListener.() -> Unit) {
        mainThread.post { target.block() }
    }

    override fun onWaiting() = deliver { onWaiting() }
    override fun onConnectionStarted(device: String) = deliver { onConnectionStarted(device) }
    override fun onDataReceived(data: RPCMessage) = deliver { onDataReceived(data) }
    override fun onConnectionLost(error: String?) = deliver { onConnectionLost(error) }
    override fun onShutdown() = deliver { onShutdown() }
}
