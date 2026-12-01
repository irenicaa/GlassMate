package pro.irenica.glass.shared.security

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

/** Small byte-level handshake used before either peer constructs the buffered JSON codec. */
object WiFiAuthentication {
    private const val CHALLENGE_PREFIX = "GLASSMATE-AUTH"
    private const val RESPONSE_PREFIX = "GLASSMATE-RESPONSE"
    private const val SUCCESS = "GLASSMATE-OK"
    private const val DENIED = "GLASSMATE-DENIED"
    private const val MAX_LINE_BYTES = 256

    @JvmStatic
    fun authenticateServer(
        input: InputStream,
        output: OutputStream,
        key: ByteArray,
        random: SecureRandom = SecureRandom(),
    ) {
        val challenge = ConnectionSecurity.newChallenge(random)
        writeLine(output, "$CHALLENGE_PREFIX ${ConnectionSecurity.PROTOCOL_VERSION} ${ConnectionSecurity.encode(challenge)}")
        val response = readParts(input, RESPONSE_PREFIX, 2)
        val candidate = runCatching {
            ConnectionSecurity.decode(response[1], ConnectionSecurity.KEY_BYTES)
        }.getOrNull()
        if (candidate == null || !ConnectionSecurity.verify(key, challenge, candidate)) {
            writeLine(output, DENIED)
            throw SecurityException("GlassMate Wi-Fi authentication failed")
        }
        writeLine(output, SUCCESS)
    }

    @JvmStatic
    fun authenticateClient(input: InputStream, output: OutputStream, key: ByteArray) {
        val request = readParts(input, CHALLENGE_PREFIX, 3)
        require(request[1].toIntOrNull() == ConnectionSecurity.PROTOCOL_VERSION) {
            "Unsupported GlassMate authentication version"
        }
        val challenge = ConnectionSecurity.decode(request[2], ConnectionSecurity.CHALLENGE_BYTES)
        val response = ConnectionSecurity.response(key, challenge)
        writeLine(output, "$RESPONSE_PREFIX ${ConnectionSecurity.encode(response)}")
        if (readLine(input) != SUCCESS) throw SecurityException("GlassMate Wi-Fi authentication was rejected")
    }

    private fun readParts(input: InputStream, prefix: String, count: Int): List<String> =
        readLine(input).split(' ').also {
            require(it.size == count && it.first() == prefix) { "Invalid GlassMate authentication message" }
        }

    private fun readLine(input: InputStream): String {
        val bytes = ArrayList<Byte>()
        while (bytes.size <= MAX_LINE_BYTES) {
            when (val value = input.read()) {
                -1 -> throw EOFException("Authentication stream ended")
                '\n'.code -> return bytes.toByteArray().toString(StandardCharsets.US_ASCII).trimEnd('\r')
                else -> bytes += value.toByte()
            }
        }
        throw SecurityException("Authentication message is too large")
    }

    private fun writeLine(output: OutputStream, value: String) {
        output.write((value + "\n").toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }
}
