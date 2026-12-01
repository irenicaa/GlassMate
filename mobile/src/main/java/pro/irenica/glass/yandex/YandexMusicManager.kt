package pro.irenica.glass.yandex

import android.content.Context
import android.util.Log
import pro.irenica.glass.R
import pro.irenica.glass.BuildConfig
import pro.irenica.glass.shared.audio.AudioTransferAPI
import pro.irenica.glass.shared.audio.AudioTransferChunk
import pro.irenica.glass.shared.audio.AudioTransferEnd
import pro.irenica.glass.shared.audio.AudioTransferStart
import pro.irenica.glass.shared.audio.AudioTransferResult
import pro.irenica.glass.shared.audio.AudioStreamStart
import pro.irenica.glass.shared.audio.AudioPlaybackCommand
import pro.irenica.glass.shared.rpc.RPCMessage
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.URI
import java.nio.ByteBuffer
import java.net.URL
import pro.irenica.glass.network.parseLocalTransferAddress
import java.security.MessageDigest
import java.util.UUID

enum class YandexMusicMode { Wave, Favorites }

data class YandexMusicState(
    val status: String = "",
    val userCode: String? = null,
    val verificationUrl: String? = null,
    val busy: Boolean = false,
    val authorized: Boolean = false,
    val currentTitle: String? = null,
    val currentArtist: String? = null,
    val currentTrackId: String? = null,
    val coverJpeg: ByteArray? = null,
    val playing: Boolean = false,
    val mode: YandexMusicMode = YandexMusicMode.Favorites,
    val shuffleEnabled: Boolean = false,
    val currentLiked: Boolean = false,
)

private data class QueuedTrack(
    val transferId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val coverJpeg: ByteArray?,
    val position: Int,
    val total: Int,
    val mode: YandexMusicMode,
    val liked: Boolean,
)

class YandexMusicManager(
    context: Context,
    private val scope: CoroutineScope,
    private val send: (RPCMessage) -> Unit,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("yandex_music", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().build()
    private val _state = MutableStateFlow(
        YandexMusicState(
            status = text(if (token() == null) R.string.music_not_authorized else R.string.status_glass_ready_for_music),
            authorized = token() != null,
        )
    )
    val state: StateFlow<YandexMusicState> = _state
    private var activeJob: Job? = null
    private var prefetchJob: Job? = null
    @Volatile private var pendingTransfer: CompletableDeferred<AudioTransferResult>? = null
    @Volatile private var pendingTransferId: String? = null
    @Volatile private var currentStreamId: String? = null
    @Volatile private var queuedTrack: QueuedTrack? = null
    @Volatile private var queuedReadyId: String? = null
    private var likedTrackIds: List<String> = emptyList()
    private var playbackTrackIds: MutableList<String> = mutableListOf()
    private val waveTracks = mutableMapOf<String, JsonObject>()
    private var playbackTrackIndex = 0
    private var accountUid: Long? = null
    private var waveSessionId: String? = null

    init {
        cleanupAudioCache()
    }

    fun onTransferResult(result: AudioTransferResult) {
        Log.i(TAG, "Transfer result id=${result.transferId} success=${result.success} message=${result.message} pending=$pendingTransferId")
        if (result.transferId == pendingTransferId) pendingTransfer?.complete(result)
        if (result.success && result.message == PLAYBACK_QUEUED && queuedTrack?.transferId == result.transferId) {
            queuedReadyId = result.transferId
        }
        if (result.success && result.message == PLAYBACK_STARTED) {
            queuedTrack?.takeIf { it.transferId == result.transferId }?.let { track ->
                queuedTrack = null
                queuedReadyId = null
                currentStreamId = result.transferId
                _state.value = _state.value.copy(
                    status = playingStatus(track.mode, track.title, track.position, track.total),
                    currentTrackId = track.trackId,
                    currentTitle = track.title,
                    currentArtist = track.artist,
                    coverJpeg = track.coverJpeg,
                    busy = false,
                    authorized = true,
                    playing = true,
                    mode = track.mode,
                    currentLiked = track.liked,
                )
            }
        }
        if (result.transferId == currentStreamId && result.success && result.message == PLAYBACK_STARTED &&
            prefetchJob?.isActive != true) {
            prefetchJob = scope.launch { prefetchNextInternal() }
        }
        if (result.transferId == currentStreamId && result.success && result.message == PLAYBACK_COMPLETE) {
            if (queuedReadyId == null) {
                prefetchJob?.cancel()
                queuedTrack = null
                scope.launch { playNextInternal() }
            }
        }
    }

    fun close() {
        activeJob?.cancel()
        prefetchJob?.cancel()
        queuedTrack = null
        queuedReadyId = null
        cleanupAudioCache()
    }

    fun authorizeOrPlayLiked() {
        if (activeJob?.isActive == true) return
        activeJob = scope.launch {
            if (token() == null) authorize() else playFirstLikedInternal()
        }
    }

    fun playFirstLiked() {
        if (activeJob?.isActive == true) return
        activeJob = scope.launch { playFirstLikedInternal() }
    }

    fun selectMode(mode: YandexMusicMode) {
        if (_state.value.mode == mode && _state.value.currentTitle != null) return
        activeJob?.cancel()
        prefetchJob?.cancel()
        queuedTrack = null
        queuedReadyId = null
        _state.value = _state.value.copy(mode = mode, busy = true, playing = false)
        activeJob = scope.launch {
            if (mode == YandexMusicMode.Wave) playFirstWaveInternal() else playFirstLikedInternal()
        }
    }

    fun toggleShuffle() {
        val enabled = !_state.value.shuffleEnabled
        _state.value = _state.value.copy(shuffleEnabled = enabled)
        if (_state.value.mode == YandexMusicMode.Favorites) {
            activeJob?.cancel()
            prefetchJob?.cancel()
            activeJob = scope.launch { playFirstLikedInternal() }
        }
    }

    fun toggleLike() {
        val trackId = _state.value.currentTrackId ?: return
        if (activeJob?.isActive == true) return
        activeJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val accessToken = token() ?: throw IllegalStateException(text(R.string.music_authorization_required))
                val uid = ensureLikes(accessToken)
                val remove = _state.value.currentLiked
                apiPost(
                    "users/$uid/likes/tracks/${if (remove) "remove" else "add-multiple"}",
                    accessToken,
                    FormBody.Builder().add("track-ids", trackId).build(),
                )
                likedTrackIds = if (remove) likedTrackIds - trackId else (likedTrackIds + trackId).distinct()
                _state.value = _state.value.copy(
                    currentLiked = !remove,
                    status = text(if (remove) R.string.music_unliked else R.string.music_liked),
                )
            }.onFailure { error ->
                _state.value = _state.value.copy(status = userMessage(error))
            }
        }
    }

    fun pause() { send(RPCMessage(AudioTransferAPI.ID,AudioPlaybackCommand(AudioPlaybackCommand.Action.Pause))); _state.value=_state.value.copy(status=text(R.string.music_paused), playing=false) }
    fun resume() { send(RPCMessage(AudioTransferAPI.ID,AudioPlaybackCommand(AudioPlaybackCommand.Action.Resume))); _state.value=_state.value.copy(status=text(R.string.music_playing), playing=true) }
    fun next() {
        send(RPCMessage(AudioTransferAPI.ID, AudioPlaybackCommand(AudioPlaybackCommand.Action.Next)))
    }
    fun previous() {
        send(RPCMessage(AudioTransferAPI.ID, AudioPlaybackCommand(AudioPlaybackCommand.Action.Previous)))
    }

    private suspend fun authorize() = withContext(Dispatchers.IO) {
        try {
            val clientId = BuildConfig.YANDEX_CLIENT_ID
            val clientSecret = BuildConfig.YANDEX_CLIENT_SECRET
            check(clientId.isNotBlank() && clientSecret.isNotBlank()) {
                text(R.string.music_oauth_not_configured)
            }
            _state.value = YandexMusicState(status = text(R.string.music_getting_auth_code), busy = true)
            val deviceId = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
                prefs.edit().putString("device_id", it).apply()
            }
            val codeJson = postForm(
                "$OAUTH_BASE/device/code",
                FormBody.Builder()
                    .add("client_id", clientId)
                    .add("device_id", deviceId)
                    .add("device_name", "Google Glass Bridge")
                    .build(),
            )
            val deviceCode = codeJson.requiredString("device_code")
            val userCode = codeJson.requiredString("user_code")
            val verificationUrl = codeJson.requiredString("verification_url")
            val interval = codeJson["interval"]?.asLong?.coerceAtLeast(1) ?: 5
            val expiresAt = System.currentTimeMillis() + (codeJson["expires_in"]?.asLong ?: 600) * 1000
            _state.value = YandexMusicState(
                status = text(R.string.music_enter_code, userCode),
                userCode = userCode,
                verificationUrl = verificationUrl,
                busy = true,
            )
            while (System.currentTimeMillis() < expiresAt) {
                delay(interval * 1000)
                val response = postFormResponse(
                    "$OAUTH_BASE/token",
                    FormBody.Builder()
                        .add("grant_type", "device_code")
                        .add("code", deviceCode)
                        .add("client_id", clientId)
                        .add("client_secret", clientSecret)
                        .build(),
                )
                if (response.first in 200..299) {
                    val json = JsonParser.parseString(response.second).asJsonObject
                    prefs.edit()
                        .putString("access_token", json.requiredString("access_token"))
                        .putString("refresh_token", json["refresh_token"]?.asString)
                        .apply()
                    _state.value = YandexMusicState(status = text(R.string.music_authorization_complete), authorized = true)
                    playFirstLikedInternal()
                    return@withContext
                }
                val error = runCatching {
                    JsonParser.parseString(response.second).asJsonObject["error"]?.asString
                }.getOrNull()
                if (error != "authorization_pending" && error != "slow_down") {
                    throw IllegalStateException(error ?: "OAuth HTTP ${response.first}")
                }
            }
            throw IllegalStateException(text(R.string.music_code_expired))
        } catch (t: Throwable) {
            _state.value = _state.value.copy(status = text(R.string.music_sign_in_failed, userMessage(t)), busy = false)
        }
    }

    private suspend fun playFirstLikedInternal() = withContext(Dispatchers.IO) {
        try {
            val accessToken = token() ?: throw IllegalStateException(text(R.string.music_authorization_required))
            _state.value = _state.value.copy(status = text(R.string.music_loading_liked), busy = true, authorized = true,
                mode = YandexMusicMode.Favorites, currentTitle = null, currentArtist = null, coverJpeg = null, playing = false)
            ensureLikes(accessToken, refresh = true)
            if (likedTrackIds.isEmpty()) throw IllegalStateException(text(R.string.music_no_liked_tracks))
            playbackTrackIds = (if (_state.value.shuffleEnabled) likedTrackIds.shuffled() else likedTrackIds).toMutableList()
            playbackTrackIndex = 0
            waveTracks.clear()
            playNextTrack(accessToken)
        } catch (t: Throwable) {
            _state.value = _state.value.copy(status = userMessage(t), busy = false, authorized = token() != null, playing = false)
        }
    }

    private suspend fun playFirstWaveInternal() = withContext(Dispatchers.IO) {
        try {
            val accessToken = token() ?: throw IllegalStateException(text(R.string.music_authorization_required))
            _state.value = _state.value.copy(status = text(R.string.music_loading_wave), busy = true, authorized = true,
                mode = YandexMusicMode.Wave, currentTitle = null, currentArtist = null, coverJpeg = null, playing = false)
            ensureLikes(accessToken)
            playbackTrackIds.clear()
            playbackTrackIndex = 0
            waveTracks.clear()
            val response = apiPostJson("rotor/session/new", accessToken, """{"seeds":["user:onyourwave"],"includeTracksInResponse":true}""")
            val result = response["result"]?.asJsonObject ?: response
            waveSessionId = result["radioSessionId"]?.asString
            appendWaveTracks(result)
            if (playbackTrackIds.isEmpty()) throw IllegalStateException(text(R.string.music_wave_empty))
            playNextTrack(accessToken)
        } catch (t: Throwable) {
            _state.value = _state.value.copy(status = userMessage(t), busy = false, authorized = token() != null, playing = false)
        }
    }

    private suspend fun playNextInternal() = withContext(Dispatchers.IO) {
        try {
            val accessToken = token() ?: throw IllegalStateException(text(R.string.music_authorization_required))
            playNextTrack(accessToken)
        } catch (t: Throwable) {
            _state.value = _state.value.copy(status = userMessage(t), busy = false, authorized = token() != null, playing = false)
        }
    }

    private suspend fun playNextTrack(accessToken: String) {
            ensureQueueAvailable(accessToken)
            val trackId = playbackTrackIds[playbackTrackIndex++]
            val track = trackInfo(trackId, accessToken)
            val title = track["title"]?.asString ?: text(R.string.yandex_music_plain)
            val artist = track["artists"]?.asJsonArray?.firstOrNull()?.asJsonObject?.get("name")?.asString.orEmpty()
            val cover = track["coverUri"]?.asString?.let(::downloadCover)
            _state.value = _state.value.copy(status = text(R.string.music_preparing_track, title), busy = true, authorized = true,
                currentTrackId = trackId, currentTitle = title, currentArtist = artist, coverJpeg = cover,
                currentLiked = trackId in likedTrackIds, playing = false)
            val streamUrl = resolveMp3(trackId, accessToken)
            val result = stream(streamUrl, trackId, title, artist, cover, false)
            if (!result.success) throw IllegalStateException(result.message)
            _state.value = _state.value.copy(
                status = playingStatus(_state.value.mode, title, playbackTrackIndex, playbackTrackIds.size),
                authorized = true,
                busy = false,
                playing = true,
            )
    }

    private suspend fun prefetchNextInternal() = withContext(Dispatchers.IO) {
        try {
            val accessToken = token() ?: return@withContext
            ensureQueueAvailable(accessToken)
            val trackId = playbackTrackIds[playbackTrackIndex++]
            val track = trackInfo(trackId, accessToken)
            val title = track["title"]?.asString ?: text(R.string.yandex_music_plain)
            val artist = track["artists"]?.asJsonArray?.firstOrNull()?.asJsonObject?.get("name")?.asString.orEmpty()
            val cover = track["coverUri"]?.asString?.let(::downloadCover)
            val result = stream(resolveMp3(trackId, accessToken), trackId, title, artist, cover, true)
            if (!result.success) Log.w(TAG, "Could not prebuffer next track: ${result.message}")
            else Log.i(TAG, "Prebuffered next track")
        } catch (error: Throwable) {
            Log.w(TAG, "Next track prebuffer failed", error)
        }
    }

    private fun ensureLikes(accessToken: String, refresh: Boolean = false): Long {
        if (!refresh && accountUid != null) return accountUid!!
        val account = apiGet("account/status", accessToken)
        val uid = account["result"].asJsonObject["account"].asJsonObject["uid"].asLong
        val likes = apiGet("users/$uid/likes/tracks", accessToken)
        val refs = likes["result"].asJsonObject["library"].asJsonObject["tracks"].asJsonArray
        accountUid = uid
        likedTrackIds = refs.mapNotNull { it.asJsonObject["id"]?.asString }
        return uid
    }

    private fun ensureQueueAvailable(accessToken: String) {
        if (playbackTrackIndex < playbackTrackIds.size) return
        if (_state.value.mode == YandexMusicMode.Favorites) {
            if (playbackTrackIds.isEmpty()) throw IllegalStateException(text(R.string.music_liked_queue_empty))
            playbackTrackIndex = 0
            if (_state.value.shuffleEnabled) playbackTrackIds.shuffle()
            return
        }
        val sessionId = waveSessionId ?: throw IllegalStateException(text(R.string.music_wave_empty))
        val queue = playbackTrackIds.joinToString(",") { "\"$it\"" }
        val response = apiPostJson("rotor/session/$sessionId/tracks", accessToken, """{"queue":[$queue]}""")
        appendWaveTracks(response["result"]?.asJsonObject ?: response)
        if (playbackTrackIndex >= playbackTrackIds.size) throw IllegalStateException(text(R.string.music_wave_empty))
    }

    private fun appendWaveTracks(result: JsonObject) {
        val sequence = result["sequence"]?.asJsonArray ?: return
        sequence.forEach { item ->
            val track = item.asJsonObject["track"]?.asJsonObject ?: return@forEach
            val id = track["id"]?.asString ?: return@forEach
            waveTracks[id] = track
            playbackTrackIds.add(id)
        }
    }

    private fun trackInfo(trackId: String, accessToken: String): JsonObject = waveTracks[trackId] ?: run {
        val tracks = apiPost(
            "tracks",
            accessToken,
            FormBody.Builder().add("track-ids", trackId).add("with-positions", "false").build(),
        )["result"].asJsonArray
        tracks.firstOrNull()?.asJsonObject ?: throw IllegalStateException(text(R.string.music_track_not_found))
    }

    private fun playingStatus(mode: YandexMusicMode, title: String, position: Int, total: Int): String =
        if (mode == YandexMusicMode.Wave) text(R.string.music_playing_wave, title)
        else text(R.string.music_playing_liked, title, position, total)

    private suspend fun stream(sourceUrl: String, trackId: String, title: String, artist: String, coverJpeg: ByteArray?, queued: Boolean): AudioTransferResult {
        val id = UUID.randomUUID().toString()
        val result = CompletableDeferred<AudioTransferResult>()
        pendingTransferId = id
        pendingTransfer = result
        if (queued) {
            queuedTrack = QueuedTrack(
                id,
                trackId,
                title,
                artist,
                coverJpeg,
                playbackTrackIndex,
                playbackTrackIds.size,
                _state.value.mode,
                trackId in likedTrackIds,
            )
            queuedReadyId = null
        } else {
            currentStreamId = id
            _state.value = _state.value.copy(
                status = text(R.string.music_preparing_glass_wifi, title),
                busy = true,
                authorized = true,
                playing = false,
            )
        }
        send(RPCMessage(AudioTransferAPI.ID, AudioStreamStart(id, title, artist, "", coverJpeg, queued)))
        return try {
            val ready = withTimeout(60_000L) { result.await() }
            Log.i(TAG, "Glass upload endpoint is ready=${ready.success}")
            if (!ready.success || !ready.message.orEmpty().startsWith(UPLOAD_READY)) return ready
            val playback = CompletableDeferred<AudioTransferResult>()
            pendingTransfer = playback
            if (!queued) _state.value = _state.value.copy(
                status = text(R.string.music_sending_wifi, title),
                busy = true,
                authorized = true,
                playing = false,
            )
            val file = download(sourceUrl, id)
            Log.i(TAG, "Downloaded ${file.length()} bytes, uploading to Glass")
            try {
                try {
                    upload(file, ready.message.substring(UPLOAD_READY.length))
                    withTimeout(60_000L) { playback.await() }
                } catch (error: java.io.IOException) {
                    Log.w(TAG, "Direct Wi-Fi audio transfer unavailable, using Bluetooth", error)
                    if (!queued) _state.value = _state.value.copy(
                        status = text(R.string.music_wifi_blocked_bluetooth, title),
                        busy = true,
                        authorized = true,
                        playing = false,
                    )
                    transfer(file, title, artist)
                }
            } finally {
                file.delete()
            }
        } finally {
            pendingTransfer = null
            pendingTransferId = null
        }
    }

    private fun upload(file: File, destination: String) {
        if (destination.startsWith("udp://")) {
            uploadUdp(file, destination)
            return
        }
        val target = parseLocalTransferAddress(destination)
        Socket().use { socket ->
            localAddressFor(target.host)?.let { socket.bind(InetSocketAddress(it, 0)) }
            socket.connect(InetSocketAddress(target.host, target.port), 15_000)
            socket.soTimeout = 30_000
            val output = socket.getOutputStream()
            val headers = buildString {
                append("POST ${target.path} HTTP/1.1\r\n")
                append("Host: ${target.host}:${target.port}\r\n")
                append("Content-Type: audio/mpeg\r\n")
                append("Content-Length: ${file.length()}\r\n")
                append("X-Audio-Sha256: ${sha256(file)}\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(headers.toByteArray(Charsets.US_ASCII))
            FileInputStream(file).use { input -> input.copyTo(output, 32 * 1024) }
            output.flush()
            val status = socket.getInputStream().bufferedReader(Charsets.US_ASCII).readLine().orEmpty()
            if (!status.startsWith("HTTP/1.1 2")) throw IllegalStateException("Glass отклонили передачу")
        }
    }

    private fun uploadUdp(file: File, destination: String) {
        val uri = URI(destination)
        val token = UUID.fromString(uri.path.removePrefix("/"))
        val address = java.net.InetAddress.getByName(uri.host)
        val chunkCount = ((file.length() + UDP_PAYLOAD_SIZE - 1) / UDP_PAYLOAD_SIZE).toInt()
        val local = localAddressFor(uri.host)
            ?: throw java.net.NoRouteToHostException(text(R.string.music_error_no_local_route))
        DatagramSocket(InetSocketAddress(local, 0)).use { socket ->
            socket.soTimeout = 1_000
            val metadata = java.io.ByteArrayOutputStream().also { bytes ->
                java.io.DataOutputStream(bytes).use { out ->
                    writeUdpHeader(out, token, -1)
                    out.writeInt(chunkCount)
                    out.writeLong(file.length())
                    out.writeUTF(sha256(file))
                }
            }.toByteArray()
            sendUdpReliable(socket, address, uri.port, metadata, -1)
            FileInputStream(file).use { input ->
                val data = ByteArray(UDP_PAYLOAD_SIZE)
                for (sequence in 0 until chunkCount) {
                    val count = input.read(data)
                    if (count <= 0) throw java.io.EOFException("Audio ended early")
                    val packet = java.io.ByteArrayOutputStream(UDP_PAYLOAD_SIZE + 32).also { bytes ->
                        java.io.DataOutputStream(bytes).use { out ->
                            writeUdpHeader(out, token, sequence)
                            out.write(data, 0, count)
                        }
                    }.toByteArray()
                    sendUdpReliable(socket, address, uri.port, packet, sequence)
                }
            }
        }
    }

    private fun localAddressFor(host: String): java.net.InetAddress? {
        val target = java.net.InetAddress.getByName(host).address
        if (target.size != 4) return null
        return java.net.NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { candidate ->
                val bytes = candidate.address
                bytes.size == 4 && !candidate.isLoopbackAddress &&
                    bytes[0] == target[0] && bytes[1] == target[1] && bytes[2] == target[2]
            }
    }

    private fun writeUdpHeader(out: java.io.DataOutputStream, token: UUID, sequence: Int) {
        out.writeInt(0x41475544)
        out.writeLong(token.mostSignificantBits)
        out.writeLong(token.leastSignificantBits)
        out.writeInt(sequence)
    }

    private fun sendUdpReliable(socket: DatagramSocket, address: java.net.InetAddress, port: Int,
                                data: ByteArray, sequence: Int) {
        repeat(UDP_RETRIES) {
            socket.send(DatagramPacket(data, data.size, address, port))
            try {
                val ack = DatagramPacket(ByteArray(4), 4)
                socket.receive(ack)
                if (ByteBuffer.wrap(ack.data, 0, ack.length).int == sequence) return
            } catch (_: java.net.SocketTimeoutException) {
                Log.w(TAG, "Retrying UDP audio chunk $sequence")
            }
        }
        throw java.net.SocketTimeoutException("Glass не подтвердили UDP-пакет $sequence")
    }

    private fun resolveMp3(trackId: String, accessToken: String): String {
        val options = apiGet("tracks/$trackId/download-info", accessToken)["result"].asJsonArray
        val pick = options.map { it.asJsonObject }
            .filter { it["codec"]?.asString.equals("mp3", true) }
            .maxByOrNull { it["bitrateInKbps"]?.asInt ?: 0 }
            ?: throw IllegalStateException("MP3-поток недоступен")
        val xml = getText(pick.requiredString("downloadInfoUrl"), null)
        fun field(name: String) = Regex("<$name>(.+?)</$name>").find(xml)?.groupValues?.get(1)
            ?: throw IllegalStateException(text(R.string.music_error_missing_field, name))
        val host = field("host")
        val path = field("path")
        val ts = field("ts")
        val secret = field("s")
        val signature = md5Hex(SALT + path.removePrefix("/") + secret)
        return "https://$host/get-mp3/$signature/$ts$path"
    }

    private fun download(url: String, trackId: String): File {
        val target = File(appContext.cacheDir, "yandex-$trackId.mp3")
        val request = Request.Builder().url(url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException(text(R.string.music_error_download_http, response.code))
            val body = response.body ?: throw IllegalStateException(text(R.string.music_error_empty_audio))
            if (body.contentLength() > MAX_AUDIO_BYTES) throw IllegalStateException(text(R.string.music_error_too_large))
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_AUDIO_BYTES) throw IllegalStateException(text(R.string.music_error_too_large))
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
        return target
    }

    private fun cleanupAudioCache() {
        appContext.cacheDir.listFiles { file -> file.name.startsWith("yandex-") && file.extension == "mp3" }
            ?.forEach { it.delete() }
    }

    private fun userMessage(error: Throwable): String = when (error) {
        is TimeoutCancellationException -> text(R.string.music_error_glass_timeout)
        is java.net.ConnectException -> text(R.string.music_error_wifi_connect)
        is java.net.SocketTimeoutException -> text(R.string.music_error_transfer_timeout)
        else -> when {
            error.message.orEmpty().contains("checksum", ignoreCase = true) -> text(R.string.music_error_checksum)
            error.message.orEmpty().contains("too large", ignoreCase = true) -> text(R.string.music_error_too_large)
            error.message.orEmpty().contains("HTTP") -> text(R.string.music_error_service, error.message.orEmpty())
            else -> error.message ?: text(R.string.music_error_playback)
        }
    }

    private fun downloadCover(template: String): ByteArray? = runCatching {
        val url = if (template.startsWith("http")) template else "https://$template"
        val request = Request.Builder().url(url.replace("%%", "200x200")).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "Cover download failed: HTTP ${response.code}")
                return@use null
            }
            val bytes = response.body?.bytes() ?: return@use null
            bytes.takeIf { it.size <= 512 * 1024 }
        }
    }.onFailure { Log.w(TAG, "Cover download failed", it) }.getOrNull()

    private suspend fun transfer(file: File, title: String, artist: String): AudioTransferResult {
        val id = UUID.randomUUID().toString()
        currentStreamId = id
        val result = CompletableDeferred<AudioTransferResult>()
        pendingTransferId = id
        pendingTransfer = result
        send(RPCMessage(AudioTransferAPI.ID, AudioTransferStart(id, title, artist, "mp3", file.length(), sha256(file))))
        FileInputStream(file).use { input ->
            val buffer = ByteArray(CHUNK_SIZE)
            var sequence = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) {
                    send(RPCMessage(AudioTransferAPI.ID, AudioTransferEnd(id, sequence)))
                    break
                }
                if (count > 0) {
                    send(RPCMessage(AudioTransferAPI.ID, AudioTransferChunk(id, sequence++, buffer.copyOf(count))))
                }
            }
        }
        _state.value = YandexMusicState(status = text(R.string.music_waiting_for_glass, title), busy = true, authorized = true)
        return try {
            withTimeout(10 * 60 * 1000L) { result.await() }
        } finally {
            pendingTransfer = null
            pendingTransferId = null
        }
    }

    private fun token(): String? = prefs.getString("access_token", null)

    private fun text(id: Int, vararg args: Any): String = appContext.getString(id, *args)

    private fun apiGet(path: String, token: String): JsonObject =
        JsonParser.parseString(getText("$API_BASE/$path", token)).asJsonObject

    private fun apiPost(path: String, token: String, body: FormBody): JsonObject =
        JsonParser.parseString(postFormResponse("$API_BASE/$path", body, token).second).asJsonObject

    private fun apiPostJson(path: String, token: String, json: String): JsonObject {
        val request = Request.Builder()
            .url("$API_BASE/$path")
            .header("Authorization", "OAuth $token")
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            return JsonParser.parseString(body).asJsonObject
        }
    }

    private fun getText(url: String, token: String?): String {
        val builder = Request.Builder().url(url).get()
        if (token != null) builder.header("Authorization", "OAuth $token")
        http.newCall(builder.build()).execute().use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                if (it.code == 403 && body.contains("missing-required-scopes", ignoreCase = true)) {
                    throw IllegalStateException(text(R.string.music_error_missing_scopes))
                }
                throw IllegalStateException("HTTP ${it.code}")
            }
            return body.ifEmpty { throw IllegalStateException(text(R.string.music_error_empty_response)) }
        }
    }

    private fun postForm(url: String, body: FormBody): JsonObject =
        JsonParser.parseString(postFormResponse(url, body).second).asJsonObject

    private fun postFormResponse(url: String, body: FormBody, token: String? = null): Pair<Int, String> {
        val builder = Request.Builder().url(url).post(body)
        if (token != null) builder.header("Authorization", "OAuth $token")
        http.newCall(builder.build()).execute().use { return it.code to it.body?.string().orEmpty() }
    }

    private fun JsonObject.requiredString(name: String): String =
        this[name]?.asString ?: throw IllegalStateException(text(R.string.music_error_missing_field, name))

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun md5Hex(value: String): String = MessageDigest.getInstance("MD5")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private const val UPLOAD_READY = "UPLOAD_READY:"
        private const val TAG = "YandexMusicManager"
        private const val API_BASE = "https://api.music.yandex.net"
        private const val OAUTH_BASE = "https://oauth.yandex.ru"
        private const val SALT = "XGRlBW9FXlekgbPrRHuSiA"
        private const val CHUNK_SIZE = 12 * 1024
        private const val UDP_PAYLOAD_SIZE = 1_200
        private const val UDP_RETRIES = 8
        private const val PLAYBACK_COMPLETE = "Playback complete"
        private const val PLAYBACK_QUEUED = "Playback queued"
        private const val PLAYBACK_STARTED = "Playback started"
        private const val MAX_AUDIO_BYTES = 64L * 1024L * 1024L
    }
}
