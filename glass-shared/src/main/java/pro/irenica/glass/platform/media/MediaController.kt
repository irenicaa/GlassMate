package pro.irenica.glass.platform.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import pro.irenica.glass.shared.media.MediaAPI
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.rpc.RPCMessage

fun interface IRPCSender { fun send(message: RPCMessage) }

class MediaController private constructor() {
    private val playback = MutableStateFlow<MediaStateData?>(null)
    private var outbound: IRPCSender? = null

    fun getState() = playback.asStateFlow()
    fun onMediaStateUpdate(state: MediaStateData) { playback.value = state }
    fun onServiceConnected() { playback.value = null }
    fun setService(sender: IRPCSender) { outbound = sender }
    fun clearService() { outbound = null; playback.value = null }
    fun sendCommand(command: MediaCommandData) {
        outbound?.send(RPCMessage(MediaAPI.ID, command))
    }

    companion object {
        @JvmStatic val instance = MediaController()
    }
}
