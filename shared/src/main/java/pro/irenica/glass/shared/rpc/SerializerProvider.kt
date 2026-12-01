package pro.irenica.glass.shared.rpc

import java.io.InputStream
import java.io.OutputStream

/** Creates the single wire codec understood by both GlassMate peers. */
object SerializerProvider {
    @JvmStatic
    fun getSerializer(input: InputStream, output: OutputStream): IMessageSerializer =
        GlassWireCodec(input, output)
}
