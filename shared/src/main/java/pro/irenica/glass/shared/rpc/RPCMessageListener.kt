package pro.irenica.glass.shared.rpc

interface RPCMessageListener {
    fun onWaiting()
    fun onConnectionStarted(device: String)
    fun onDataReceived(data: RPCMessage)
    fun onConnectionLost(error: String?)
    fun onShutdown()
}
