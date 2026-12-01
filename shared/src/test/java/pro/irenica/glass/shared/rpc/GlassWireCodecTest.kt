package pro.irenica.glass.shared.rpc

import com.google.gson.JsonParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pro.irenica.glass.shared.BinaryData
import pro.irenica.glass.shared.apps.AppInstallRequest
import pro.irenica.glass.shared.audio.AudioPlaybackCommand
import pro.irenica.glass.shared.calendar.CalendarEventData
import pro.irenica.glass.shared.calendar.CalendarUpdate
import pro.irenica.glass.shared.contacts.ContactCommand
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceHello
import pro.irenica.glass.shared.device.DeviceProtocol
import pro.irenica.glass.shared.media.sync.MediaItemData
import pro.irenica.glass.shared.media.sync.MediaListResponse
import pro.irenica.glass.shared.navigation.NavigationRoute
import pro.irenica.glass.shared.navigation.NavigationStep
import pro.irenica.glass.shared.navigation.NavigationTarget
import pro.irenica.glass.shared.notes.VoiceNoteData
import pro.irenica.glass.shared.notifications.NotificationCommand
import pro.irenica.glass.shared.notifications.NotificationData
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class GlassWireCodecTest {
    @Test fun providerSelectsGlassWireFormat() {
        assertTrue(SerializerProvider.getSerializer(emptyInput(), ByteArrayOutputStream()) is GlassWireCodec)
    }

    @Test fun unknownPayloadTypesAreBlocked() {
        val attack = """{"service":"unsafe","type":"java.io.File","payload":{"path":"/tmp/x"}}"""
        val failure = assertThrows(Exception::class.java) { codecFor(attack).readMessage() }
        assertTrue(failure.message.orEmpty().contains("Invalid GlassMate message"))
    }

    @Test fun binaryPayloadSupportsCurrentAndLegacyForms() {
        val prefix = """{"service":"notifications","type":"pro.irenica.glass.shared.notifications.NotificationData","payload":{"action":"Posted","icon":{"bytes":"""
        val suffix = """, "mimeType":"image/png"}}}"""
        val modern = codecFor(prefix + "\"AQID/w==\"" + suffix).readMessage()!!.payload as NotificationData
        val legacy = codecFor(prefix + "[1,2,3,-1]" + suffix).readMessage()!!.payload as NotificationData
        assertArrayEquals(byteArrayOf(1, 2, 3, -1), modern.icon!!.bytes)
        assertArrayEquals(modern.icon!!.bytes, legacy.icon!!.bytes)
    }

    @Test fun binaryPayloadWritesBase64AndLineDelimiter() {
        val notification = NotificationData().apply {
            action = NotificationData.Action.Posted
            icon = BinaryData(byteArrayOf(1, 2, 3, -1), "image/png")
        }
        val bytes = encode(RPCMessage("notifications", notification))
        val root = JsonParser.parseString(bytes.decodeToString()).asJsonObject
        assertEquals("AQID/w==", root["payload"].asJsonObject["icon"].asJsonObject["bytes"].asString)
        assertEquals('\n'.code.toByte(), bytes.last())
    }

    @Test fun registeredProtocolObjectsSurviveRoundTrip() {
        val hello = roundTrip("device", DeviceHello(
            DeviceProtocol.CURRENT_VERSION, DeviceProtocol.ROLE_GLASS_XE, "1.0", 1,
            "Google", "Glass 1", "4.4.4", 19,
            arrayOf(DeviceProtocol.CAPABILITY_GPS, DeviceProtocol.CAPABILITY_AUDIO_UPLOAD),
        )) as DeviceHello
        assertEquals("Glass 1", hello.model)
        assertTrue(hello.supports(DeviceProtocol.CAPABILITY_AUDIO_UPLOAD))

        val media = roundTrip("media_sync", MediaListResponse(
            arrayOf(MediaItemData("id-1", "photo.jpg", "image/jpeg", 1234, 5678)), null,
        )) as MediaListResponse
        assertEquals("photo.jpg", media.items.single().name)

        val contact = roundTrip("contacts", ContactCommand("c1", "+70000000000", ContactCommand.Action.Call)) as ContactCommand
        assertEquals(ContactCommand.Action.Call, contact.action)
        assertEquals("+70000000000", contact.phone)

        val device = roundTrip("device", DeviceCommand(DeviceCommand.Action.FindSound)) as DeviceCommand
        assertEquals(DeviceCommand.Action.FindSound, device.action)

        val apk = roundTrip("apps", AppInstallRequest("request-1", "tool.apk", 42, "a".repeat(64))) as AppInstallRequest
        assertEquals("tool.apk", apk.fileName)
        assertEquals(42, apk.size)
    }

    @Test fun userActionObjectsSurviveRoundTrip() {
        val reply = roundTrip(
            "Notifications",
            NotificationCommand("key", NotificationCommand.Action.Execute, 2, "On my way"),
        ) as NotificationCommand
        assertEquals(2, reply.actionIndex)
        assertEquals("On my way", reply.replyText)

        val calendar = roundTrip("calendar", CalendarUpdate(
            arrayOf(CalendarEventData(7, "Meeting", "Office", 10, 20, false)),
        )) as CalendarUpdate
        assertEquals("Meeting", calendar.events.single().title)

        val note = roundTrip("voice_notes", VoiceNoteData("n1", "Buy milk", 123)) as VoiceNoteData
        assertEquals("Buy milk", note.text)

        val route = roundTrip("navigation", NavigationRoute(
            NavigationTarget(55.0, 37.0, "Home"),
            arrayOf(NavigationStep("turn right", "Main", 100.0, 20.0)), 100.0, 20.0, 1,
        )) as NavigationRoute
        assertEquals("turn right", route.steps.single().instruction)

        val audio = roundTrip("audio_transfer", AudioPlaybackCommand(AudioPlaybackCommand.Action.Pause)) as AudioPlaybackCommand
        assertEquals(AudioPlaybackCommand.Action.Pause, audio.action)
    }

    private fun roundTrip(service: String, payload: java.io.Serializable): Any =
        GlassWireCodec(ByteArrayInputStream(encode(RPCMessage(service, payload))), ByteArrayOutputStream())
            .readMessage()!!.payload!!

    private fun encode(message: RPCMessage): ByteArray = ByteArrayOutputStream().also { sink ->
        GlassWireCodec(emptyInput(), sink).writeMessage(message)
    }.toByteArray()

    private fun codecFor(line: String) = GlassWireCodec(
        ByteArrayInputStream((line + "\n").encodeToByteArray()), ByteArrayOutputStream(),
    )

    private fun emptyInput() = ByteArrayInputStream(byteArrayOf())
}
