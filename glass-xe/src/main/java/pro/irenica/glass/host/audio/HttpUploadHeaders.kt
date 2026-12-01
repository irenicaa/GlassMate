package pro.irenica.glass.host.audio

import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

class HttpUploadHeaders private constructor(
    @JvmField val requestLine: String,
    @JvmField val contentLength: Long,
    @JvmField val contentSha256: String
) {
    companion object {
        private const val HEADER_LIMIT = 16 * 1024
        private val CHECKSUM = Regex("[0-9a-fA-F]{64}")

        @JvmStatic
        @Throws(IOException::class)
        fun read(source: InputStream): HttpUploadHeaders {
            val header = ByteArray(HEADER_LIMIT)
            var size = 0
            var tail = 0
            while (size < header.size) {
                val next = source.read()
                if (next == -1) throw IOException("Upload ended before the header was complete")
                header[size++] = next.toByte()
                tail = when {
                    tail == 0 && next == '\r'.code -> 1
                    tail == 1 && next == '\n'.code -> 2
                    tail == 2 && next == '\r'.code -> 3
                    tail == 3 && next == '\n'.code -> 4
                    next == '\r'.code -> 1
                    else -> 0
                }
                if (tail == 4) return parse(header.copyOf(size))
            }
            throw IOException("HTTP header exceeds $HEADER_LIMIT bytes")
        }

        @Throws(IOException::class)
        private fun parse(raw: ByteArray): HttpUploadHeaders {
            val lines = String(raw, StandardCharsets.US_ASCII).split("\r\n")
            val request = lines.firstOrNull()?.takeIf(String::isNotBlank)
                ?: throw IOException("HTTP request line is missing")
            val values = lines.drop(1)
                .mapNotNull { line ->
                    val separator = line.indexOf(':')
                    if (separator <= 0) null
                    else line.substring(0, separator).trim().lowercase(Locale.US) to
                        line.substring(separator + 1).trim()
                }
                .toMap()
            val length = values["content-length"]?.toLongOrNull()
                ?: throw IOException("Audio length is missing or invalid")
            if (length < 0) throw IOException("Audio length cannot be negative")
            val checksum = values["x-audio-sha256"]
                ?.takeIf(CHECKSUM::matches)
                ?.lowercase(Locale.US)
                ?: throw IOException("Audio checksum is missing or invalid")
            return HttpUploadHeaders(request, length, checksum)
        }
    }
}
