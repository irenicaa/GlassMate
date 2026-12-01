package pro.irenica.glass.shared.rpc

interface IMessageSerializer {
    @Throws(Exception::class)
    fun writeMessage(message: RPCMessage?)

    @Throws(Exception::class)
    fun readMessage(): RPCMessage?

    @Throws(Exception::class)
    fun isReady(): Boolean
}
