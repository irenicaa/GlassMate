package pro.irenica.glass.network

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalTransferAddressTest {
    @Test fun acceptsPrivateTokenEndpoint() {
        assertEquals(
            LocalTransferAddress("192.168.43.12", 49152, "/one-time-token"),
            parseLocalTransferAddress("http://192.168.43.12:49152/one-time-token"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPublicAddress() {
        parseLocalTransferAddress("http://8.8.8.8:49152/token")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCredentials() {
        parseLocalTransferAddress("http://user@192.168.1.2:49152/token")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPathTraversal() {
        parseLocalTransferAddress("http://192.168.1.2:49152/../token")
    }
}
