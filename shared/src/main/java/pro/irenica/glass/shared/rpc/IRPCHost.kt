package pro.irenica.glass.shared.rpc

import android.content.Context

interface IRPCHost {
    fun start(context: Context)
    fun send(message: RPCMessage)
    fun stop()
}
