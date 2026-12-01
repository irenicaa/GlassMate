package pro.irenica.glass.host.notes

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceCommandResult
import pro.irenica.glass.shared.notes.VoiceNoteData
import pro.irenica.glass.shared.notes.VoiceNotesAPI
import pro.irenica.glass.shared.rpc.RPCMessage
import java.util.UUID

class VoiceNoteActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val recognizer = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_note_prompt))
        }
        runCatching { startActivityForResult(recognizer, SPEECH_REQUEST) }
            .onFailure { complete(false, it.localizedMessage ?: getString(R.string.voice_note_unavailable)) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SPEECH_REQUEST) return
        val spoken = data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            ?.takeIf(String::isNotEmpty)
        if (resultCode != RESULT_OK || spoken == null) {
            complete(false, getString(R.string.voice_note_cancelled))
            return
        }
        messageSink?.send(
            RPCMessage(
                VoiceNotesAPI.ID,
                VoiceNoteData(UUID.randomUUID().toString(), spoken, System.currentTimeMillis())
            )
        )
        complete(true, spoken)
    }

    private fun complete(success: Boolean, detail: String) {
        messageSink?.send(
            RPCMessage(
                "device",
                DeviceCommandResult(DeviceCommand.Action.StartVoiceNote, success, detail)
            )
        )
        finish()
    }

    fun interface Sender {
        fun send(message: RPCMessage)
    }

    companion object {
        private const val SPEECH_REQUEST = 419
        @Volatile private var messageSink: Sender? = null

        @JvmStatic fun setSender(sender: Sender?) {
            messageSink = sender
        }
    }
}
