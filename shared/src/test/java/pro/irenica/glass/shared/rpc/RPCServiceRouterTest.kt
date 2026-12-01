package pro.irenica.glass.shared.rpc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RPCServiceRouterTest {
    @Test fun routesOnlyKnownServiceNames() {
        val received = mutableListOf<Any?>()
        val router = RPCServiceRouter().apply { register("demo") { received += it.payload } }
        assertTrue(router.dispatch(RPCMessage("demo", "value")))
        assertFalse(router.dispatch(RPCMessage("other", null)))
        assertEquals(listOf("value"), received)
    }

    @Test fun duplicateRouteIsRejected() {
        val router = RPCServiceRouter().apply { register("demo") {} }
        assertThrows(IllegalStateException::class.java) { router.register("demo") {} }
    }
}
