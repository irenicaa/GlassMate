package pro.irenica.glass.platform.rpc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionUtilsTest {
    @Test
    fun acceptsPrivateHotspotGateways() {
        assertTrue(ConnectionUtils.isPossiblyTethering("10.42.0.1"))
        assertTrue(ConnectionUtils.isPossiblyTethering("172.16.0.1"))
        assertTrue(ConnectionUtils.isPossiblyTethering("172.31.255.254"))
        assertTrue(ConnectionUtils.isPossiblyTethering("192.168.43.1"))
    }

    @Test
    fun rejectsPublicAndMalformedAddresses() {
        assertFalse(ConnectionUtils.isPossiblyTethering("8.8.8.8"))
        assertFalse(ConnectionUtils.isPossiblyTethering("172.32.0.1"))
        assertFalse(ConnectionUtils.isPossiblyTethering("192.169.0.1"))
        assertFalse(ConnectionUtils.isPossiblyTethering("10.0.0.999"))
        assertFalse(ConnectionUtils.isPossiblyTethering("not-an-address"))
    }
}
