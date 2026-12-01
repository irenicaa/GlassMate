package pro.irenica.glass.shared.rpc

import android.content.Context

interface IRPCClient {
    fun start(context: Context, listener: RPCMessageListener)
    fun send(message: RPCMessage)
    fun stop()
}
