package pro.irenica.glass.network

import java.net.URL

data class LocalTransferAddress(val host: String, val port: Int, val path: String)

/** Accepts only tokenized HTTP endpoints on private IPv4 networks. */
fun parseLocalTransferAddress(value: String): LocalTransferAddress {
    val url = URL(value)
    require(url.protocol == "http" && url.userInfo == null && url.query == null && url.ref == null) {
        "Glass прислал небезопасный адрес передачи"
    }
    val parts = url.host.split('.').mapNotNull(String::toIntOrNull)
    val privateAddress = parts.size == 4 && parts.all { it in 0..255 } && (
        parts[0] == 10 ||
            (parts[0] == 172 && parts[1] in 16..31) ||
            (parts[0] == 192 && parts[1] == 168)
        )
    require(privateAddress && url.port in 1024..65535) { "Glass прислал недопустимый сетевой адрес" }
    require(url.path.startsWith('/') && url.path.length in 2..200 && !url.path.contains("..")) {
        "Glass прислал недопустимый путь передачи"
    }
    return LocalTransferAddress(url.host, url.port, url.path)
}
