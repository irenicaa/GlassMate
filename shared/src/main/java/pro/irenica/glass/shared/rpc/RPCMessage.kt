package pro.irenica.glass.shared.rpc

import java.io.Serializable

class RPCMessage(
    @JvmField val service: String?,
    @JvmField val type: String?,
    @JvmField val payload: Any?,
) : Serializable {
    constructor(service: String?, payload: Serializable?) : this(
        service = service,
        type = payload?.javaClass?.name,
        payload = payload,
    )

    val isDisconnect: Boolean get() = service == null
}
