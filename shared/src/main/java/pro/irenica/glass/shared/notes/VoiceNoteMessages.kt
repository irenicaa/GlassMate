package pro.irenica.glass.shared.notes

import java.io.Serializable

class VoiceNoteData(
    @JvmField val id: String,
    @JvmField val text: String,
    @JvmField val createdAt: Long
) : Serializable

object VoiceNotesAPI { const val ID = "voice_notes" }
