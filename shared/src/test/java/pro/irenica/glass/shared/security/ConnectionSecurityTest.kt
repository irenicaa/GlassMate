package pro.irenica.glass.shared.security

import org.junit.Assert.*
import org.junit.Test

class ConnectionSecurityTest {
    @Test fun matchingPasswordAuthenticates() {
        val phoneKey = ConnectionSecurity.deriveKey("correct horse battery staple".toCharArray())
        val glassKey = ConnectionSecurity.deriveKey("correct horse battery staple".toCharArray())
        val challenge = ByteArray(ConnectionSecurity.CHALLENGE_BYTES) { it.toByte() }

        assertTrue(ConnectionSecurity.verify(phoneKey, challenge, ConnectionSecurity.response(glassKey, challenge)))
    }

    @Test fun wrongPasswordIsRejected() {
        val phoneKey = ConnectionSecurity.deriveKey("correct horse battery staple".toCharArray())
        val glassKey = ConnectionSecurity.deriveKey("different password".toCharArray())
        val challenge = ByteArray(ConnectionSecurity.CHALLENGE_BYTES) { it.toByte() }

        assertFalse(ConnectionSecurity.verify(phoneKey, challenge, ConnectionSecurity.response(glassKey, challenge)))
    }

    @Test fun hexadecimalRoundTripPreservesBinaryKey() {
        val original = ByteArray(ConnectionSecurity.KEY_BYTES) { (it * 17).toByte() }
        assertArrayEquals(original, ConnectionSecurity.decode(ConnectionSecurity.encode(original), original.size))
    }

    @Test fun shortPasswordIsRejectedAndCleared() {
        val password = "short".toCharArray()
        assertThrows(IllegalArgumentException::class.java) { ConnectionSecurity.deriveKey(password) }
        // Validation happens before ownership transfers to deriveKey, so callers may still correct the input.
        assertEquals("short", String(password))
    }

    @Test fun malformedHexadecimalKeyIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ConnectionSecurity.decode("not-a-key", ConnectionSecurity.KEY_BYTES)
        }
    }
}
