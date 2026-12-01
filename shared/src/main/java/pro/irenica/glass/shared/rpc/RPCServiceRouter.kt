package pro.irenica.glass.shared.rpc

class RPCServiceRouter {
    fun interface Handler { fun handle(message: RPCMessage) }

    private val routes = linkedMapOf<String, Handler>()

    @Synchronized
    fun register(serviceId: String, handler: Handler) {
        require(serviceId.isNotBlank()) { "Service id must not be blank" }
        check(serviceId !in routes) { "Service already registered: $serviceId" }
        routes[serviceId] = handler
    }

    @Synchronized
    fun dispatch(message: RPCMessage): Boolean {
        val route = routes[message.service] ?: return false
        route.handle(message)
        return true
    }

    @Synchronized
    fun serviceIds(): Array<String> = routes.keys.toTypedArray()
}
