package pro.irenica.glass.shared

import java.io.Serializable

class BinaryData() : Serializable {
    @JvmField var bytes: ByteArray = byteArrayOf()
    @JvmField var mimeType: String? = null

    constructor(content: ByteArray, contentType: String) : this() {
        bytes = content
        mimeType = contentType
    }

    fun hasContent(): Boolean = bytes.isNotEmpty()
}
