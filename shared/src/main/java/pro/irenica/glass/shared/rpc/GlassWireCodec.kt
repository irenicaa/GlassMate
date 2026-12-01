package pro.irenica.glass.shared.rpc

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import java.io.*
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** One JSON envelope per UTF-8 line. Both transports use this codec. */
internal class GlassWireCodec(source: InputStream, sink: OutputStream) : IMessageSerializer {
    private val input = BufferedReader(InputStreamReader(source, StandardCharsets.UTF_8))
    private val output = BufferedWriter(OutputStreamWriter(sink, StandardCharsets.UTF_8))
    private val json: Gson = GsonBuilder()
        .registerTypeHierarchyAdapter(ByteArray::class.java, ByteArrayJsonAdapter)
        .create()

    override fun isReady(): Boolean = input.ready()

    override fun writeMessage(message: RPCMessage?) {
        val envelope = json.toJsonTree(message)
        output.run {
            write(envelope.toString())
            newLine()
            flush()
        }
    }

    override fun readMessage(): RPCMessage? {
        val line = input.readLine() ?: return null
        require(line.length <= MAX_ENVELOPE_LENGTH) { "GlassMate message is too large" }

        try {
            val envelope = JsonParser.parseString(line).asJsonObject
            val service = envelope.optionalText(SERVICE)
            if (service == null) return RPCMessage(null, null, null)

            val typeName = envelope.optionalText(TYPE)
            val body = envelope.get(PAYLOAD)
            val bodyType = typeName?.let(RpcPayloadRegistry::resolve)
            if (typeName != null && bodyType == null) {
                throw JsonParseException("Payload type is not allowed: $typeName")
            }
            val payload = if (bodyType == null || body == null || body.isJsonNull) {
                null
            } else {
                json.fromJson<Any>(body, bodyType)
            }
            return RPCMessage(service, typeName, payload)
        } catch (failure: RuntimeException) {
            throw Exception("Invalid GlassMate message", failure)
        }
    }

    private fun com.google.gson.JsonObject.optionalText(key: String): String? =
        get(key)?.takeUnless(JsonElement::isJsonNull)?.asString

    @OptIn(ExperimentalEncodingApi::class)
    private object ByteArrayJsonAdapter : JsonSerializer<ByteArray>, JsonDeserializer<ByteArray> {
        override fun serialize(
            value: ByteArray?,
            ignoredType: Type?,
            ignoredContext: JsonSerializationContext?,
        ): JsonElement = value?.let { JsonPrimitive(Base64.encode(it)) }
            ?: JsonNull.INSTANCE

        override fun deserialize(
            value: JsonElement?,
            ignoredType: Type?,
            ignoredContext: JsonDeserializationContext?,
        ): ByteArray? = when {
            value == null || value.isJsonNull -> null
            value.isJsonPrimitive -> decodeText(value.asString)
            value.isJsonArray -> decodeLegacyArray(value.asJsonArray)
            else -> throw JsonParseException("Binary value must be Base64 text")
        }

        private fun decodeText(encoded: String): ByteArray = try {
            Base64.decode(encoded)
        } catch (failure: IllegalArgumentException) {
            throw JsonParseException("Malformed Base64 data", failure)
        }

        private fun decodeLegacyArray(values: JsonArray): ByteArray =
            ByteArray(values.size()) { index ->
                val number = values[index].asInt
                if (number !in -128..255) throw JsonParseException("Invalid byte value: $number")
                number.toByte()
            }
    }

    private companion object {
        const val SERVICE = "service"
        const val TYPE = "type"
        const val PAYLOAD = "payload"
        const val MAX_ENVELOPE_LENGTH = 12 * 1024 * 1024
    }
}
