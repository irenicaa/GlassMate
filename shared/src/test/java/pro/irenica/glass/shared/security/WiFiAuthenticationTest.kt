package pro.irenica.glass.shared.security

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class WiFiAuthenticationTest {
    @Test fun matchingKeysCompleteHandshake() {
        val key = ConnectionSecurity.deriveKey("long test password".toCharArray())
        val result = handshake(key, key)
        assertNull(result.serverFailure.get())
        assertNull(result.clientFailure.get())
    }

    @Test fun mismatchedKeysAreRejectedByBothPeers() {
        val phone = ConnectionSecurity.deriveKey("phone test password".toCharArray())
        val glass = ConnectionSecurity.deriveKey("glass test password".toCharArray())
        val result = handshake(phone, glass)
        assertNotNull(result.serverFailure.get())
        assertNotNull(result.clientFailure.get())
    }

    private fun handshake(serverKey: ByteArray, clientKey: ByteArray): Result {
        val serverInput = PipedInputStream()
        val clientOutput = PipedOutputStream(serverInput)
        val clientInput = PipedInputStream()
        val serverOutput = PipedOutputStream(clientInput)
        val result = Result()
        val server = thread {
            runCatching {
                WiFiAuthentication.authenticateServer(
                    serverInput, serverOutput, serverKey,
                    SecureRandom.getInstance("SHA1PRNG").apply { setSeed(byteArrayOf(1, 2, 3)) },
                )
            }.onFailure(result.serverFailure::set)
        }
        val client = thread {
            runCatching { WiFiAuthentication.authenticateClient(clientInput, clientOutput, clientKey) }
                .onFailure(result.clientFailure::set)
        }
        server.join(5_000)
        client.join(5_000)
        serverInput.close(); serverOutput.close(); clientInput.close(); clientOutput.close()
        return result
    }

    private class Result {
        val serverFailure = AtomicReference<Throwable?>()
        val clientFailure = AtomicReference<Throwable?>()
    }
}
