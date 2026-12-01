package pro.irenica.glass.host.audio;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.util.Log;

import pro.irenica.glass.shared.audio.AudioTransferChunk;
import pro.irenica.glass.shared.audio.AudioTransferEnd;
import pro.irenica.glass.shared.audio.AudioTransferStart;
import pro.irenica.glass.shared.audio.AudioStreamStart;
import pro.irenica.glass.shared.audio.AudioPlaybackCommand;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketTimeoutException;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.UUID;

public class AudioTransferPlayer {
    private static final String TAG = "AudioTransferPlayer";

    private final Context context;
    private File target;
    private FileOutputStream output;
    private AudioTransferStart transfer;
    private int nextSequence;
    private long receivedBytes;
    private MediaPlayer player;
    private File playingFile;
    private File queuedFile;
    private AudioStreamStart queuedStart;
    private PlaybackListener queuedListener;
    private ServerSocket uploadServer;
    private DatagramSocket udpUploadServer;
    private static final long MAX_AUDIO_BYTES = 64L * 1024L * 1024L;

    public AudioTransferPlayer(Context context) {
        this.context = context.getApplicationContext();
    }

    public interface PlaybackListener {
        void onResult(String transferId, boolean success, String message);
    }

    public synchronized void stream(final AudioStreamStart start, final PlaybackListener listener) {
        resetTransfer();
        closeUploadServer();
        closeUdpUploadServer();
        if (!start.queued && player != null) {
            player.release();
            player = null;
        }
        if (!start.queued) deletePlayingFile();
        deleteQueuedFile();
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            int value = wifi.getConnectionInfo().getIpAddress();
            String ip = (value & 0xff) + "." + ((value >> 8) & 0xff) + "." +
                    ((value >> 16) & 0xff) + "." + ((value >> 24) & 0xff);
            final String token = UUID.randomUUID().toString();
            if (value == 0) throw new IOException("Glass is not connected to Wi-Fi");
            final ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName(ip));
            uploadServer = server;
            server.setSoTimeout(60000);
            listener.onResult(start.transferId, true,
                    "UPLOAD_READY:http://" + ip + ":" + server.getLocalPort() + "/" + token);
            new Thread(() -> receiveUpload(server, token, start, listener), "GlassAudioWifiUpload").start();
        } catch (Exception e) {
            Log.e(TAG, "Could not prepare Wi-Fi upload", e);
            listener.onResult(start.transferId, false, e.getMessage());
        }
    }

    private void receiveUdpUpload(DatagramSocket server, UUID token, AudioStreamStart start,
                                  PlaybackListener listener) {
        String safeTransferId = start.transferId != null
                ? start.transferId.replaceAll("[^a-zA-Z0-9-]", "") : "unknown";
        File file = new File(context.getCacheDir(), "yandex-wifi-" + safeTransferId + ".mp3");
        long expectedLength = -1;
        String expectedHash = null;
        int expectedChunks = -1;
        int nextChunk = 0;
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock transferLock = power != null
                ? power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlassMate:AudioUpload") : null;
        if (transferLock != null) transferLock.acquire(120_000L);
        try (DatagramSocket ignored = server; FileOutputStream target = new FileOutputStream(file)) {
            byte[] buffer = new byte[1500];
            while (expectedChunks < 0 || nextChunk < expectedChunks) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                server.receive(packet);
                java.io.DataInputStream input = new java.io.DataInputStream(
                        new java.io.ByteArrayInputStream(packet.getData(), 0, packet.getLength()));
                if (input.readInt() != 0x41475544 || input.readLong() != token.getMostSignificantBits()
                        || input.readLong() != token.getLeastSignificantBits()) continue;
                int sequence = input.readInt();
                if (sequence == -1) {
                    expectedChunks = input.readInt();
                    expectedLength = input.readLong();
                    expectedHash = input.readUTF();
                    if (expectedLength <= 0 || expectedLength > MAX_AUDIO_BYTES || expectedChunks <= 0) {
                        throw new IOException("Invalid audio metadata");
                    }
                    sendUdpAck(server, packet, sequence);
                } else if (sequence == nextChunk && expectedChunks > 0) {
                    byte[] data = new byte[input.available()];
                    input.readFully(data);
                    target.write(data);
                    nextChunk++;
                    sendUdpAck(server, packet, sequence);
                } else if (sequence < nextChunk) {
                    sendUdpAck(server, packet, sequence);
                }
            }
            target.flush();
            if (file.length() != expectedLength) throw new IOException("Audio length mismatch");
            if (!sha256(file).equalsIgnoreCase(expectedHash)) throw new IOException("Audio checksum mismatch");
            synchronized (this) {
                if (udpUploadServer == server) udpUploadServer = null;
                if (start.queued && player != null) {
                    queuedFile = file;
                    queuedStart = start;
                    queuedListener = listener;
                    listener.onResult(start.transferId, true, "Playback queued");
                    Log.i(TAG, "Queued Wi-Fi audio upload");
                } else {
                    playUploaded(file, start, listener);
                }
            }
        } catch (Exception e) {
            if (!file.delete()) Log.w(TAG, "Could not delete failed UDP upload " + file);
            Log.e(TAG, "Wi-Fi UDP upload failed", e);
            listener.onResult(start.transferId, false, e.getMessage());
        } finally {
            if (transferLock != null && transferLock.isHeld()) transferLock.release();
            synchronized (this) { if (udpUploadServer == server) udpUploadServer = null; }
        }
    }

    private static void sendUdpAck(DatagramSocket socket, DatagramPacket source, int sequence)
            throws IOException {
        byte[] ack = new byte[4];
        java.nio.ByteBuffer.wrap(ack).putInt(sequence);
        socket.send(new DatagramPacket(ack, ack.length, source.getAddress(), source.getPort()));
    }

    private void receiveUpload(ServerSocket server, String token, AudioStreamStart start,
                               PlaybackListener listener) {
        String safeTransferId = start.transferId != null
                ? start.transferId.replaceAll("[^a-zA-Z0-9-]", "") : "unknown";
        File file = new File(context.getCacheDir(), "yandex-wifi-" + safeTransferId + ".mp3");
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock transferLock = power != null
                ? power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlassMate:AudioUpload") : null;
        if (transferLock != null) transferLock.acquire(120_000L);
        try (ServerSocket ignored = server; Socket socket = server.accept()) {
            socket.setSoTimeout(30000);
            InputStream raw = socket.getInputStream();
            HttpUploadHeaders headers = HttpUploadHeaders.read(raw);
            String request = headers.requestLine;
            if (request == null || !request.equals("POST /" + token + " HTTP/1.1")) {
                throw new IOException("Invalid upload request");
            }
            long length = headers.contentLength;
            if (length <= 0) throw new IOException("Missing audio length");
            if (length > MAX_AUDIO_BYTES) throw new IOException("Audio file is too large");
            try (FileOutputStream target = new FileOutputStream(file)) {
                byte[] buffer = new byte[32 * 1024];
                long remaining = length;
                while (remaining > 0) {
                    int read = raw.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                    if (read < 0) throw new IOException("Upload ended early");
                    target.write(buffer, 0, read);
                    remaining -= read;
                }
            }
            if (!sha256(file).equalsIgnoreCase(headers.contentSha256)) {
                throw new IOException("Audio checksum mismatch");
            }
            socket.getOutputStream().write(
                    "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("US-ASCII"));
            synchronized (this) {
                if (uploadServer == server) uploadServer = null;
                if (start.queued && player != null) {
                    queuedFile = file;
                    queuedStart = start;
                    queuedListener = listener;
                    listener.onResult(start.transferId, true, "Playback queued");
                    Log.i(TAG, "Queued Wi-Fi audio upload");
                } else {
                    playUploaded(file, start, listener);
                }
            }
        } catch (Exception e) {
            if (!file.delete()) Log.w(TAG, "Could not delete failed upload " + file);
            Log.e(TAG, "Wi-Fi upload failed", e);
            listener.onResult(start.transferId, false, e.getMessage());
        } finally {
            if (transferLock != null && transferLock.isHeld()) transferLock.release();
            synchronized (this) {
                if (uploadServer == server) uploadServer = null;
            }
        }
    }

    private void playUploaded(File file, AudioStreamStart start, PlaybackListener listener)
            throws IOException {
        maximizeMusicVolume();
        showNowPlaying(start);
        playingFile = file;
        player = new MediaPlayer();
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        setLocalDataSource(player, file);
        player.setOnPreparedListener(mp -> {
            mp.start();
            Log.i(TAG, "Playing Wi-Fi audio upload");
            listener.onResult(start.transferId, true, "Playback started");
        });
        player.setOnErrorListener((mp, what, extra) -> {
            listener.onResult(start.transferId, false, "MediaPlayer error " + what + "/" + extra);
            return true;
        });
        player.setOnCompletionListener(mp -> {
            listener.onResult(start.transferId, true, "Playback complete");
            synchronized (AudioTransferPlayer.this) {
                mp.release();
                if (player == mp) player = null;
                deletePlayingFile();
                if (queuedFile != null) {
                    File nextFile = queuedFile;
                    AudioStreamStart nextStart = queuedStart;
                    PlaybackListener nextListener = queuedListener;
                    queuedFile = null;
                    queuedStart = null;
                    queuedListener = null;
                    try {
                        playUploaded(nextFile, nextStart, nextListener);
                    } catch (IOException error) {
                        if (!nextFile.delete()) Log.w(TAG, "Could not delete failed queued file " + nextFile);
                        nextListener.onResult(nextStart.transferId, false, error.getMessage());
                    }
                }
            }
        });
        player.prepareAsync();
    }

    private void showNowPlaying(AudioStreamStart start) {
        YandexNowPlayingActivity.update(start);
        context.startActivity(new Intent(context, YandexNowPlayingActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    public synchronized void start(AudioTransferStart start) throws IOException {
        resetTransfer();
        String extension = start.fileExtension != null && start.fileExtension.matches("[a-zA-Z0-9]{1,5}")
                ? start.fileExtension : "mp3";
        String safeTransferId = start.transferId != null
                ? start.transferId.replaceAll("[^a-zA-Z0-9-]", "") : "unknown";
        target = new File(context.getCacheDir(), "yandex-" + safeTransferId + "." + extension);
        output = new FileOutputStream(target, false);
        transfer = start;
        nextSequence = 0;
        receivedBytes = 0;
        Log.i(TAG, "Receiving Bluetooth audio (" + start.totalBytes + " bytes)");
    }

    public synchronized void chunk(AudioTransferChunk chunk) throws IOException {
        if (transfer == null || output == null || !transfer.transferId.equals(chunk.transferId)) {
            throw new IOException("Chunk does not belong to the active transfer");
        }
        if (chunk.sequence != nextSequence) {
            throw new IOException("Expected chunk " + nextSequence + ", got " + chunk.sequence);
        }
        if (chunk.data == null || chunk.data.length == 0) {
            throw new IOException("Empty audio chunk");
        }
        output.write(chunk.data);
        receivedBytes += chunk.data.length;
        nextSequence++;
    }

    public synchronized String finish(AudioTransferEnd end) throws Exception {
        if (transfer == null || !transfer.transferId.equals(end.transferId)) {
            throw new IOException("End does not belong to the active transfer");
        }
        output.flush();
        output.close();
        output = null;
        if (end.chunkCount != nextSequence || receivedBytes != transfer.totalBytes) {
            throw new IOException("Incomplete audio: " + receivedBytes + "/" + transfer.totalBytes);
        }
        String actualHash = sha256(target);
        if (!actualHash.equalsIgnoreCase(transfer.sha256)) {
            throw new IOException("Audio checksum mismatch");
        }
        play(target);
        String transferId = transfer.transferId;
        Log.i(TAG, "Playing Bluetooth audio upload");
        transfer = null;
        return transferId;
    }

    public synchronized void release() {
        closeUploadServer();
        closeUdpUploadServer();
        resetTransfer();
        if (player != null) {
            player.release();
            player = null;
        }
        deletePlayingFile();
        deleteQueuedFile();
    }

    public synchronized String control(AudioPlaybackCommand command) {
        if (command.action == AudioPlaybackCommand.Action.SetVolume) {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return "Audio service unavailable";
            int percent = Math.max(0, Math.min(100, command.volumePercent));
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(max * percent / 100f), 0);
            return "Volume " + percent + "%";
        }
        if (command.action == AudioPlaybackCommand.Action.Next) {
            if (queuedFile == null || queuedStart == null || queuedListener == null) {
                return "Next track is still buffering";
            }
            File nextFile = queuedFile;
            AudioStreamStart nextStart = queuedStart;
            PlaybackListener nextListener = queuedListener;
            queuedFile = null;
            queuedStart = null;
            queuedListener = null;
            if (player != null) {
                player.setOnCompletionListener(null);
                player.stop();
                player.release();
                player = null;
            }
            deletePlayingFile();
            try {
                playUploaded(nextFile, nextStart, nextListener);
                return "Playing next track";
            } catch (IOException error) {
                if (!nextFile.delete()) Log.w(TAG, "Could not delete failed next file " + nextFile);
                nextListener.onResult(nextStart.transferId, false, error.getMessage());
                return "Could not play next track";
            }
        }
        if (player == null) return "No active Yandex Music playback";
        switch (command.action) {
            case Pause: if (player.isPlaying()) player.pause(); return "Paused";
            case Resume: if (!player.isPlaying()) player.start(); return "Playing";
            case Stop: player.stop(); player.release(); player=null; deletePlayingFile(); return "Stopped";
            case Previous: player.seekTo(0); if (!player.isPlaying()) player.start(); return "Restarted";
            default: return "Unsupported command";
        }
    }

    private void play(File file) throws IOException {
        maximizeMusicVolume();
        if (player != null) {
            player.release();
            deletePlayingFile();
        }
        playingFile = file;
        player = new MediaPlayer();
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        setLocalDataSource(player, file);
        player.setOnPreparedListener(MediaPlayer::start);
        player.setOnCompletionListener(mp -> {
            Log.i(TAG, "Playback complete");
            synchronized (AudioTransferPlayer.this) {
                mp.release();
                if (player == mp) player = null;
                deletePlayingFile();
            }
        });
        player.prepareAsync();
    }

    private void maximizeMusicVolume() {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio != null) {
            audio.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                    0);
        }
    }

    private static void setLocalDataSource(MediaPlayer player, File file) throws IOException {
        try (FileInputStream input = new FileInputStream(file)) {
            player.setDataSource(input.getFD());
        }
    }

    private void deletePlayingFile() {
        if (playingFile != null) {
            if (!playingFile.delete()) Log.w(TAG, "Could not delete " + playingFile);
            playingFile = null;
        }
    }

    private void deleteQueuedFile() {
        if (queuedFile != null) {
            if (!queuedFile.delete()) Log.w(TAG, "Could not delete " + queuedFile);
            queuedFile = null;
        }
        queuedStart = null;
        queuedListener = null;
    }

    private void resetTransfer() {
        if (output != null) {
            try { output.close(); } catch (IOException ignored) {}
        }
        output = null;
        transfer = null;
        nextSequence = 0;
        receivedBytes = 0;
        if (target != null && target.exists() && target != playingFile && !target.delete()) {
            Log.w(TAG, "Could not delete incomplete transfer " + target);
        }
        target = null;
    }

    private void closeUploadServer() {
        if (uploadServer == null) return;
        try { uploadServer.close(); } catch (IOException ignored) {}
        uploadServer = null;
    }

    private void closeUdpUploadServer() {
        if (udpUploadServer == null) return;
        udpUploadServer.close();
        udpUploadServer = null;
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[16 * 1024];
        try (FileInputStream input = new FileInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read > 0) digest.update(buffer, 0, read);
            }
        }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format("%02x", value));
        return result.toString();
    }
}
