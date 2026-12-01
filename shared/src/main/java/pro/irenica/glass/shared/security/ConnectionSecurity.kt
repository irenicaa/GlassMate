package pro.irenica.glass.shared.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Authentication primitives shared by the phone and legacy Glass Wi-Fi transports. */
object ConnectionSecurity {
    const val PROTOCOL_VERSION = 1
    const val CHALLENGE_BYTES = 32
    const val KEY_BYTES = 32
    const val MIN_PASSWORD_LENGTH = 8

    private const val PBKDF2_ITERATIONS = 50_000
    private const val AUTH_CONTEXT = "GlassMate-WiFi-v1:"
    private val DERIVATION_SALT = "pro.irenica.glass.connection.v1".toByteArray(Charsets.UTF_8)

    @JvmStatic
    fun deriveKey(password: CharArray): ByteArray {
        require(password.size >= MIN_PASSWORD_LENGTH) {
            "Connection password must contain at least $MIN_PASSWORD_LENGTH characters"
        }
        val specification = PBEKeySpec(password, DERIVATION_SALT, PBKDF2_ITERATIONS, KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(specification).encoded
        } finally {
            specification.clearPassword()
            password.fill('\u0000')
        }
    }

    @JvmStatic
    fun newChallenge(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(CHALLENGE_BYTES).also(random::nextBytes)

    @JvmStatic
    fun response(key: ByteArray, challenge: ByteArray): ByteArray {
        require(key.size == KEY_BYTES) { "Invalid connection key" }
        require(challenge.size == CHALLENGE_BYTES) { "Invalid authentication challenge" }
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(AUTH_CONTEXT.toByteArray(Charsets.UTF_8) + challenge)
        }
    }

    @JvmStatic
    fun verify(key: ByteArray, challenge: ByteArray, candidate: ByteArray): Boolean =
        candidate.size == KEY_BYTES && MessageDigest.isEqual(response(key, challenge), candidate)

    @JvmStatic
    fun encode(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @JvmStatic
    fun decode(encoded: String, expectedBytes: Int): ByteArray {
        require(encoded.length == expectedBytes * 2 && encoded.all(::isHexDigit)) { "Invalid hexadecimal value" }
        return ByteArray(expectedBytes) { index ->
            encoded.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun isHexDigit(value: Char): Boolean =
        value in '0'..'9' || value in 'a'..'f' || value in 'A'..'F'
}
