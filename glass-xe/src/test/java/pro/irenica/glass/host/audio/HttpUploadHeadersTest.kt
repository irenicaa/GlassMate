package pro.irenica.glass.host.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

class HttpUploadHeadersTest {
    @Test fun `parser stops exactly before binary payload`() {
        val checksum = "89abcdef".repeat(8)
        val payload = byteArrayOf(0x7f, 0x00, 0x55, 0x33)
        val text = "POST /upload HTTP/1.1\r\nContent-Length: 4\r\n" +
            "X-Audio-Sha256: $checksum\r\n\r\n"
        val stream = ByteArrayInputStream(text.toByteArray(StandardCharsets.US_ASCII) + payload)

        val result = HttpUploadHeaders.read(stream)

        assertEquals("POST /upload HTTP/1.1", result.requestLine)
        assertEquals(4L, result.contentLength)
        assertEquals(checksum, result.contentSha256)
        assertArrayEquals(payload, stream.readBytes())
    }

    @Test(expected = IOException::class)
    fun `parser rejects an incomplete header`() {
        HttpUploadHeaders.read(ByteArrayInputStream("GET / HTTP/1.1\r\n".toByteArray()))
    }

    @Test(expected = IOException::class)
    fun `parser requires a numeric content length`() {
        parse("Content-Length: four\r\nX-Audio-Sha256: ${"0".repeat(64)}")
    }

    @Test(expected = IOException::class)
    fun `parser requires a sha256 checksum`() {
        parse("Content-Length: 4")
    }

    private fun parse(headers: String) {
        val request = "POST /upload HTTP/1.1\r\n$headers\r\n\r\n"
        HttpUploadHeaders.read(ByteArrayInputStream(request.toByteArray(StandardCharsets.US_ASCII)))
    }
}
