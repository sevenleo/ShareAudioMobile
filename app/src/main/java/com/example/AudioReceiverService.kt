package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import org.json.JSONObject

class AudioReceiverService : Service() {

    companion object {
        private const val TAG = "AudioReceiverService"
        private const val CHANNEL_ID = "share_audio_receiver_channel"
        private const val NOTIFICATION_ID = 1048

        const val ACTION_START = "com.example.receiver.action.START"
        const val ACTION_STOP = "com.example.receiver.action.STOP"
        const val EXTRA_IP = "com.example.receiver.extra.IP"

        sealed class State {
            object Stopped : State()
            object Connecting : State()
            data class Connected(val ipAddress: String, val codec: String) : State()
            data class Error(val message: String) : State()
        }

        private val _receiverState = MutableStateFlow<State>(State.Stopped)
        val receiverState: StateFlow<State> = _receiverState.asStateFlow()
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var receiveJob: Job? = null

    private var audioTrack: AudioTrack? = null
    private var mediaCodec: MediaCodec? = null

    inner class LocalBinder : Binder() {
        fun getService(): AudioReceiverService = this@AudioReceiverService
    }

    override fun onBind(intent: Intent?): IBinder {
        return binder
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_START -> {
                val ip = intent.getStringExtra(EXTRA_IP)
                if (ip != null) {
                    startReceiver(ip)
                } else {
                    stopReceiver()
                }
            }
            ACTION_STOP -> {
                stopReceiver()
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startReceiver(ip: String) {
        stopReceiver()

        _receiverState.value = State.Connecting
        startForegroundWithNotification("Connecting to $ip...")

        receiveJob = serviceScope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            var inputStream: BufferedInputStream? = null
            try {
                // Step 1: Fetch codec info from /info
                val infoUrl = URL("http://$ip:8080/info")
                val infoConnection = infoUrl.openConnection() as HttpURLConnection
                infoConnection.connectTimeout = 3000
                infoConnection.readTimeout = 3000
                var codec = "opus"
                try {
                    if (infoConnection.responseCode == 200) {
                        val responseText = infoConnection.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(responseText)
                        codec = json.optString("codec", "opus")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to fetch /info, defaulting to Opus", e)
                } finally {
                    infoConnection.disconnect()
                }

                _receiverState.value = State.Connected(ip, codec)
                updateNotification("Connected to $ip ($codec)")

                // Step 2: Initialize AudioTrack
                val sampleRate = 48000
                val channelConfig = AudioFormat.CHANNEL_OUT_STEREO
                val audioFormat = AudioFormat.ENCODING_PCM_16BIT
                val minBufferSize = AudioTrack.getMinBufferSize(sampleRate, channelConfig, audioFormat)
                val bufferSize = (minBufferSize * 2).coerceAtLeast(16384)

                audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(audioFormat)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelConfig)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                audioTrack?.play()

                // Step 3: Initialize MediaCodec for Opus if needed
                if (codec == "opus") {
                    val mediaFormat = MediaFormat.createAudioFormat("audio/opus", sampleRate, 2)
                    val csd0 = ByteBuffer.wrap(byteArrayOf(
                        0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64,
                        1, 2, 0, 0, 0x80.toByte(), 0xbb.toByte(), 0, 0,
                        0, 0, 0
                    ))
                    mediaFormat.setByteBuffer("csd-0", csd0)

                    mediaCodec = MediaCodec.createDecoderByType("audio/opus")
                    mediaCodec?.configure(mediaFormat, null, null, 0)
                    mediaCodec?.start()
                }

                // Step 4: Stream read loop
                val streamUrl = URL("http://$ip:8080/stream")
                connection = streamUrl.openConnection() as HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 0
                connection.requestMethod = "GET"
                connection.setRequestProperty("Connection", "keep-alive")

                if (connection.responseCode != 200) {
                    throw Exception("Server returned code ${connection.responseCode}")
                }

                inputStream = BufferedInputStream(connection.inputStream)

                if (codec == "opus") {
                    val lengthBuffer = ByteArray(2)
                    while (isActive) {
                        var bytesRead = 0
                        while (bytesRead < 2) {
                            val r = inputStream.read(lengthBuffer, bytesRead, 2 - bytesRead)
                            if (r == -1) throw Exception("Stream closed unexpectedly")
                            bytesRead += r
                        }
                        val len = ((lengthBuffer[0].toInt() and 0xFF) shl 8) or (lengthBuffer[1].toInt() and 0xFF)
                        if (len <= 0 || len > 65536) continue

                        val payload = ByteArray(len)
                        var payloadBytesRead = 0
                        while (payloadBytesRead < len) {
                            val r = inputStream.read(payload, payloadBytesRead, len - payloadBytesRead)
                            if (r == -1) throw Exception("Stream closed unexpectedly")
                            payloadBytesRead += r
                        }

                        decodeAndPlayOpus(payload)
                    }
                } else {
                    val pcmBuffer = ByteArray(4096)
                    while (isActive) {
                        val r = inputStream.read(pcmBuffer)
                        if (r == -1) throw Exception("Stream closed unexpectedly")
                        if (r > 0) {
                            audioTrack?.write(pcmBuffer, 0, r)
                        }
                    }
                }

            } catch (e: Exception) {
                if (isActive) {
                    Log.e(TAG, "Receiver thread encountered an error", e)
                    _receiverState.value = State.Error(e.localizedMessage ?: "Connection lost")
                    updateNotification("Error: ${e.localizedMessage ?: "Connection lost"}")
                }
            } finally {
                try { inputStream?.close() } catch (e: Exception) {}
                try { connection?.disconnect() } catch (e: Exception) {}
                cleanupAudio()
            }
        }
    }

    private fun decodeAndPlayOpus(payload: ByteArray) {
        val codec = mediaCodec ?: return
        val track = audioTrack ?: return

        try {
            val inputBufferIndex = codec.dequeueInputBuffer(10000)
            if (inputBufferIndex >= 0) {
                val inputBuffer = codec.getInputBuffer(inputBufferIndex)
                inputBuffer?.clear()
                inputBuffer?.put(payload)
                codec.queueInputBuffer(inputBufferIndex, 0, payload.size, System.nanoTime() / 1000, 0)
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var outputBufferIndex = codec.dequeueOutputBuffer(bufferInfo, 10000)
            while (outputBufferIndex >= 0) {
                val outputBuffer = codec.getOutputBuffer(outputBufferIndex)
                if (outputBuffer != null && bufferInfo.size > 0) {
                    val pcmBytes = ByteArray(bufferInfo.size)
                    outputBuffer.position(bufferInfo.offset)
                    outputBuffer.get(pcmBytes)
                    track.write(pcmBytes, 0, pcmBytes.size)
                }
                codec.releaseOutputBuffer(outputBufferIndex, false)
                outputBufferIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in Opus decoding/playback", e)
        }
    }

    private fun cleanupAudio() {
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (e: Exception) {}
        audioTrack = null

        try {
            mediaCodec?.stop()
            mediaCodec?.release()
        } catch (e: Exception) {}
        mediaCodec = null
    }

    private fun stopReceiver() {
        receiveJob?.cancel()
        receiveJob = null
        cleanupAudio()
        _receiverState.value = State.Stopped
    }

    private fun startForegroundWithNotification(contentText: String) {
        val notification = createNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, createNotification(contentText))
    }

    private fun createNotification(contentText: String): Notification {
        val stopIntent = Intent(this, AudioReceiverService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )

        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ShareAudioLite Receiver")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ShareAudioLite Receiver",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Receiving audio stream over LAN"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopReceiver()
        serviceScope.cancel()
        super.onDestroy()
    }
}
